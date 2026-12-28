package com.ktv.ai.tools;

import com.ktv.ai.client.BookingClient;
import com.ktv.ai.context.AttachmentCollector;
import com.ktv.ai.context.ProposalCollector;
import com.ktv.ai.model.record.storage.PendingAction;
import com.ktv.ai.model.record.tool.AiToolError;
import com.ktv.ai.model.record.tool.AvailableRoomsResult;
import com.ktv.ai.model.record.tool.BookingDetailResult;
import com.ktv.ai.model.record.tool.PackageListResult;
import com.ktv.ai.model.record.tool.PrepareBookingResult;
import com.ktv.ai.model.record.tool.PrepareCancelResult;
import com.ktv.ai.model.record.tool.StoreRoomsResult;
import com.ktv.ai.model.record.tool.StoreSearchResult;
import com.ktv.ai.model.vo.attachment.AiAttachment;
import com.ktv.ai.model.vo.client.BookingPrecheckVO;
import com.ktv.ai.model.vo.client.BookingVO;
import com.ktv.ai.model.vo.proposal.AiBookProposal;
import com.ktv.ai.model.vo.proposal.AiBookProposalSummary;
import com.ktv.ai.model.vo.proposal.AiCancelProposal;
import com.ktv.ai.model.vo.proposal.AiCancelProposalSummary;
import com.ktv.ai.service.AiQueryService;
import com.ktv.ai.storage.AiPendingActionStore;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.function.Function;

import static com.ktv.common.constant.BookingConstant.BOOKING_CONFIRMED;
import static com.ktv.common.constant.BookingConstant.BOOKING_PENDING_PAYMENT;

/**
 * AI 智能预约助手工具集（5 个只读 + 2 个两阶段准备 = 7 个 @Tool）。
 *
 * <p>只读：searchStores / listStoreRooms / queryPackages / queryAvailableRooms / getBookingDetail；
 * 两阶段准备：prepareBooking / prepareCancel（只预检 + 写 Redis pending + 写请求内 {@link ProposalCollector}，
 * 不写业务表、不锁座、不调 createBooking/cancelBooking；真正写操作只在 POST /api/ai/confirm 由服务端执行）。
 *
 * <p><b>身份约定</b>：customerId 绝不作为 @Tool 参数暴露给模型，由对话链路通过 Spring AI
 * {@link ToolContext} 传入（key = {@link #CTX_CUSTOMER_ID}，值可为 Long 或数字字符串）；
 * 工具内从 ToolContext 取，缺失按 40101 返回结构化错误。
 *
 * <p><b>确认令牌约定</b>：confirmToken 由服务端 UUID 生成，只写入 Redis pending 与 collector（→ HTTP 响应 proposal），
 * 绝不放入返回给模型的结果对象、不进入 prompt/会话 JSON。
 *
 * <p><b>附件约定</b>：只读工具成功时把对应附件写入 ToolContext 中的 {@link AttachmentCollector}
 * （collector 缺失时忽略、不使只读查询失败；失败/error 不写附件）；最终附件由收集器收敛为最多 2 张
 * （可选 1 张 STORES + 1 张主结果卡）。
 *
 * <p><b>错误约定</b>：Feign/业务/参数异常一律转成结构化 error（复用 ResultCode，不新增错误码），
 * 不向对话链路冒泡；日志只记异常类型，不打印敏感参数。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingAssistantTools {

    /** ToolContext 中存放当前登录顾客 ID 的 key（由对话链路从 UserContext 取出后传入） */
    public static final String CTX_CUSTOMER_ID = "customerId";
    /** ToolContext 中存放请求内 proposal 收集器（ProposalCollector）的 key */
    public static final String CTX_PROPOSAL_HOLDER = "proposalHolder";
    /** ToolContext 中存放请求内只读附件收集器（AttachmentCollector）的 key */
    public static final String CTX_ATTACHMENT_HOLDER = "attachmentHolder";

    private static final ZoneId ZONE_SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final AiQueryService aiQueryService;
    private final AiPendingActionStore pendingActionStore;
    private final BookingClient bookingClient;

    // ===========================================================================
    // 一级方法：7 个 @Tool（5 只读 + 2 两阶段准备）
    // ===========================================================================

    @Tool(name = "searchStores",
            description = "查询营业中的 KTV 门店，可按城市和门店名称关键字筛选；一次返回全部匹配门店（最多 50 家），结果含门店名称、城市区县、地址、联系电话、营业时间、营业状态。"
                    + "结果可同时用于回答单店地址/电话/营业时间；若返回提示结果不完整或为空，按提示更换城市或门店名称关键字重新查询，不要断定门店不存在或未营业。只读，不下单。")
    public StoreSearchResult searchStores(
            @ToolParam(description = "城市（地级市名，如 北京、上海、广州）；不确定或用户只说了门店名时不要传；不要把店名前缀里的县/区名（如 星洲、云溪、青岚）当作城市", required = false) String city,
            @ToolParam(description = "门店名称关键字；不传则不过滤", required = false) String keyword,
            ToolContext toolContext) {
        return execute(() -> {
            StoreSearchResult result = aiQueryService.searchStores(city, keyword);
            putAttachment(toolContext, result.toAttachment());
            return result;
        }, StoreSearchResult::failed);
    }

    @Tool(name = "listStoreRooms",
            description = "查询某门店有哪些包厢、房型和容纳人数（纯浏览，不需要时间、人数或时长）。只读。")
    public StoreRoomsResult listStoreRooms(
            @ToolParam(description = "门店ID（数字字符串）", required = true) String storeId,
            @ToolParam(description = "房型ID（数字字符串），可选；传了只返回该房型的包厢", required = false) String roomTypeId,
            ToolContext toolContext) {
        return execute(() -> {
            Long sid = parsePositiveLong(storeId, "门店ID");
            Long rtid = isBlank(roomTypeId) ? null : parsePositiveLong(roomTypeId, "房型ID");
            StoreRoomsResult result = aiQueryService.listStoreRooms(sid, rtid);
            putAttachment(toolContext, result.toAttachment());
            return result;
        }, StoreRoomsResult::failed);
    }

    @Tool(name = "queryPackages",
            description = "查询在售套餐（名称、价格、时长），按套餐时长升序；可按门店ID过滤（只返回该门店可用的套餐，并带门店名称），也可按房型ID过滤；两个参数都可选，不传则返回全部套餐。只读。")
    public PackageListResult queryPackages(
            @ToolParam(description = "门店ID（数字字符串），可选；传了只返回该门店可用的套餐", required = false) String storeId,
            @ToolParam(description = "房型ID（数字字符串），可选；传了只返回适用于该房型的套餐", required = false) String roomTypeId,
            ToolContext toolContext) {
        return execute(() -> {
            Long sid = isBlank(storeId) ? null : parsePositiveLong(storeId, "门店ID");
            Long rtid = isBlank(roomTypeId) ? null : parsePositiveLong(roomTypeId, "房型ID");
            PackageListResult result = aiQueryService.queryPackages(sid, rtid);
            putAttachment(toolContext, result.toAttachment());
            return result;
        }, PackageListResult::failed);
    }

    @Tool(name = "queryAvailableRooms",
            description = "查询指定门店在指定开始时间、时长、人数下各包厢是否可约（已考虑营业时间、3 分钟清洁缓冲与当前占用），最多返回 10 间（可约优先）；只读，不占座、不下单。")
    public AvailableRoomsResult queryAvailableRooms(
            @ToolParam(description = "门店ID（数字字符串）", required = true) String storeId,
            @ToolParam(description = "开始时间，ISO 本地时间格式，例如 2026-12-23T20:00:00", required = true) String startTime,
            @ToolParam(description = "预约时长（分钟），正整数，例如 120", required = true) Integer durationMinutes,
            @ToolParam(description = "人数，可选，正整数；传了只返回能容纳该人数的包厢", required = false) Integer people,
            ToolContext toolContext) {
        return execute(() -> {
            Long sid = parsePositiveLong(storeId, "门店ID");
            if (durationMinutes == null) {
                throw new BizException(ResultCode.PARAM_ERROR, "时长不能为空");
            }
            LocalDateTime start = parseStartTime(startTime);
            AvailableRoomsResult result = aiQueryService.queryAvailableRooms(sid, start, durationMinutes, people);
            putAttachment(toolContext, result.toAttachment());
            return result;
        }, AvailableRoomsResult::failed);
    }

    @Tool(name = "getBookingDetail",
            description = "查询当前登录顾客自己的预约：传 bookingId 查单条详情（只能查本人预约）；不传则按 status（可选，如 PENDING_PAYMENT/CONFIRMED/CANCELLED/EXPIRED）与 limit（默认 5，最大 10）返回本人预约列表。只读。")
    public BookingDetailResult getBookingDetail(
            @ToolParam(description = "预约ID（数字字符串），可选；不传则返回本人预约列表", required = false) String bookingId,
            @ToolParam(description = "预约状态过滤，可选：PENDING_PAYMENT/CONFIRMED/IN_USE/COMPLETED/CANCELLED/EXPIRED", required = false) String status,
            @ToolParam(description = "返回条数，可选，默认 5，最大 10", required = false) Integer limit,
            ToolContext toolContext) {
        return execute(() -> {
            Long customerId = requireCustomerId(toolContext);
            Long bid = isBlank(bookingId) ? null : parsePositiveLong(bookingId, "预约ID");
            BookingDetailResult result = aiQueryService.getBookingDetail(customerId, bid, status, limit);
            putAttachment(toolContext, result.toAttachment());
            return result;
        }, BookingDetailResult::failed);
    }

    @Tool(name = "prepareBooking",
            description = "预检并生成待确认预约方案（不写库、不占座、不下单）：必须先用只读工具确认门店/包厢/套餐/时间/可约性后再调用。成功后只告知用户已生成预约确认信息并请在确认卡片点击确认，不得声称已下单成功，不得编造或索取确认令牌。")
    public PrepareBookingResult prepareBooking(
            @ToolParam(description = "包厢ID（数字字符串）", required = true) String roomId,
            @ToolParam(description = "套餐ID（数字字符串）", required = true) String setMealId,
            @ToolParam(description = "开始时间，ISO 本地时间格式，例如 2026-12-23T20:00:00", required = true) String startTime,
            ToolContext toolContext) {
        return execute(() -> prepareBookingAction(roomId, setMealId, startTime, toolContext),
                PrepareBookingResult::failed);
    }

    @Tool(name = "prepareCancel",
            description = "预检并生成待确认取消方案（不写库、不真正取消）：必须先用 getBookingDetail 找到本人预约后再调用，仅待支付/已确认的预约可取消。成功后提示用户在确认卡片确认取消，不得声称已取消成功，不得编造或索取确认令牌。")
    public PrepareCancelResult prepareCancel(
            @ToolParam(description = "预约ID（数字字符串）", required = true) String bookingId,
            ToolContext toolContext) {
        return execute(() -> prepareCancelAction(bookingId, toolContext), PrepareCancelResult::failed);
    }

    // ===========================================================================
    // 二级方法：一级方法的内部实现，按所属一级方法分组
    // ===========================================================================

    // ------------------------------ prepareBooking ------------------------------

    /** 预检 + 写 pending + 写 collector；返回给模型的结果不含 confirmToken。 */
    private PrepareBookingResult prepareBookingAction(String roomId, String setMealId, String startTime,
                                                      ToolContext toolContext) {
        Long customerId = requireCustomerId(toolContext);
        ProposalCollector collector = requireHolder(toolContext);
        Long rid = parsePositiveLong(roomId, "包厢ID");
        Long mid = parsePositiveLong(setMealId, "套餐ID");
        LocalDateTime start = parseStartTime(startTime);
        // 完整预检/报价：失败如 40901/40905/40906/40401/40902 抛 BizException，由 execute 转结构化 error
        BookingPrecheckVO precheck = aiQueryService.precheckBooking(customerId, rid, mid, start);

        // 服务端生成一次性令牌与过期时间；写 Redis pending（TTL 300s）后再写 collector
        ConfirmTiming timing = buildConfirmTiming();
        pendingActionStore.save(timing.getToken(), PendingAction.book(
                customerId, rid, mid, precheck.getStartTime(), precheck.getPayableAmount(), timing.getExpiresAt()));
        AiBookProposalSummary summary = new AiBookProposalSummary(
                precheck.getStoreName(), precheck.getRoomName(), precheck.getRoomTypeName(),
                precheck.getSetMealName(), precheck.getStartTime(), precheck.getEndTime(),
                precheck.getDurationMinutes(), precheck.getPayableAmount());
        collector.set(AiBookProposal.of(timing.getToken(), timing.getExpiresAt(), summary));

        // 返回给模型的结果不含 confirmToken
        return PrepareBookingResult.ok(precheck.getStoreName(), precheck.getRoomName(),
                precheck.getRoomTypeName(), precheck.getSetMealName(), precheck.getStartTime(),
                precheck.getEndTime(), precheck.getDurationMinutes(), precheck.getPayableAmount());
    }

    // ------------------------------ prepareCancel ------------------------------

    /** 校验本人预约与可取消状态 + 写 pending + 写 collector；返回给模型的结果不含 confirmToken。 */
    private PrepareCancelResult prepareCancelAction(String bookingId, ToolContext toolContext) {
        Long customerId = requireCustomerId(toolContext);
        ProposalCollector collector = requireHolder(toolContext);
        Long bid = parsePositiveLong(bookingId, "预约ID");
        // 归属校验：不存在 40401、非本人 40302 原样由 getMyBooking 抛出，工具转结构化 error
        BookingVO booking = bookingClient.requireGetMyBooking(bid, customerId);
        String status = booking.getBookingStatus();
        if (!BOOKING_PENDING_PAYMENT.equals(status) && !BOOKING_CONFIRMED.equals(status)) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }

        ConfirmTiming timing = buildConfirmTiming();
        pendingActionStore.save(timing.getToken(), PendingAction.cancel(
                customerId, bid, booking.getBookingNo(), timing.getExpiresAt()));
        AiCancelProposalSummary summary = new AiCancelProposalSummary(
                booking.getBookingId(), booking.getBookingNo(), booking.getStoreName(),
                booking.getRoomName(), booking.getStartTime(), status);
        collector.set(AiCancelProposal.of(timing.getToken(), timing.getExpiresAt(), summary));

        // 返回给模型的结果不含 confirmToken
        return PrepareCancelResult.ok(booking.getBookingId(), booking.getBookingNo(),
                booking.getStoreName(), booking.getRoomName(), booking.getStartTime(), status);
    }

    // ------------------------------ 附件收集与错误包装 ------------------------------

    /** 只读工具成功时写附件；collector 缺失（如工具被直接单测/非 chat 链路调用）忽略，不影响只读查询结果。 */
    private static void putAttachment(ToolContext toolContext, AiAttachment attachment) {
        if (attachment == null || toolContext == null) {
            return;
        }
        Object raw = toolContext.getContext().get(CTX_ATTACHMENT_HOLDER);
        if (raw instanceof AttachmentCollector collector) {
            collector.put(attachment);
        }
    }

    /** 统一工具异常包装：业务异常保留原码与原文案，其他异常记类型并返回 50001。 */
    private static <T> T execute(ToolAction<T> action, Function<AiToolError, T> failedResult) {
        try {
            return action.run();
        } catch (RuntimeException ex) {
            return failedResult.apply(toToolError(ex));
        }
    }

    private static AiToolError toToolError(RuntimeException ex) {
        if (ex instanceof BizException biz) {
            String message = biz.getMessage();
            return new AiToolError(biz.getResultCode().getCode(),
                    message == null || message.isBlank() ? biz.getResultCode().getMessage() : message);
        }
        // 非业务异常（如 Feign 连接异常）：只记类型，不打印敏感参数/堆栈给模型
        log.warn("AI工具执行异常: {}", ex.getClass().getSimpleName());
        return new AiToolError(ResultCode.SYSTEM_ERROR.getCode(), "查询失败，请稍后重试");
    }

    // ------------------------------ 参数解析与上下文读取 ------------------------------

    private static ProposalCollector requireHolder(ToolContext toolContext) {
        Object raw = toolContext == null ? null : toolContext.getContext().get(CTX_PROPOSAL_HOLDER);
        if (raw instanceof ProposalCollector collector) {
            return collector;
        }
        // collector 缺失视为调用环境异常：50001 结构化错误，且不写 pending（避免产生无人可确认的令牌）
        throw new BizException(ResultCode.SYSTEM_ERROR, "AI确认上下文缺失");
    }

    private static ConfirmTiming buildConfirmTiming() {
        return new ConfirmTiming(UUID.randomUUID().toString().replace("-", ""),
                LocalDateTime.now().plus(AiPendingActionStore.TTL).withNano(0));
    }

    private static Long requireCustomerId(ToolContext toolContext) {
        Object raw = toolContext == null ? null : toolContext.getContext().get(CTX_CUSTOMER_ID);
        if (raw == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        if (raw instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.valueOf(raw.toString().trim());
        } catch (NumberFormatException ex) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
    }

    private static Long parsePositiveLong(String raw, String fieldName) {
        if (isBlank(raw)) {
            throw new BizException(ResultCode.PARAM_ERROR, fieldName + "不能为空");
        }
        long value;
        try {
            value = Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            throw new BizException(ResultCode.PARAM_ERROR, fieldName + "必须为数字");
        }
        if (value <= 0) {
            throw new BizException(ResultCode.PARAM_ERROR, fieldName + "必须为正整数");
        }
        return value;
    }

    /** 支持 ISO 本地时间（2026-12-23T20:00:00 / 2026-12-23T20:00）与带偏移的 ISO 时间（+08:00，转上海本地时间）。 */
    private static LocalDateTime parseStartTime(String raw) {
        if (isBlank(raw)) {
            throw new BizException(ResultCode.PARAM_ERROR, "开始时间不能为空");
        }
        String text = raw.trim();
        try {
            return LocalDateTime.parse(text);
        } catch (DateTimeParseException ignored) {
            try {
                return OffsetDateTime.parse(text).atZoneSameInstant(ZONE_SHANGHAI).toLocalDateTime();
            } catch (DateTimeParseException ex) {
                throw new BizException(ResultCode.PARAM_ERROR,
                        "开始时间格式错误，请使用 ISO 格式，例如 2026-12-23T20:00:00");
            }
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    // ------------------------------ 内部类型 ------------------------------

    @FunctionalInterface
    private interface ToolAction<T> {
        T run();
    }

    @Getter
    @AllArgsConstructor
    private static class ConfirmTiming {
        private final String token;
        private final LocalDateTime expiresAt;
    }
}
