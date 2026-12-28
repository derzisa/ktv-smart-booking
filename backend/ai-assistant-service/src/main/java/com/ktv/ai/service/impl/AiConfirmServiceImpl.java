package com.ktv.ai.service.impl;

import com.ktv.ai.client.BookingClient;
import com.ktv.ai.model.dto.chat.AiConfirmRequest;
import com.ktv.ai.model.dto.client.InternalAiBookingCreateRequest;
import com.ktv.ai.model.dto.client.InternalAiCustomerRequest;
import com.ktv.ai.model.record.storage.PendingAction;
import com.ktv.ai.model.vo.client.BookingCreateResult;
import com.ktv.ai.model.vo.client.BookingCreationAcceptedVO;
import com.ktv.ai.service.AiConfirmService;
import com.ktv.ai.storage.AiPendingActionStore;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * AI 两阶段确认执行实现。
 *
 * <p>顺序固定（安全关键）：
 * 登录/参数 → 开关（50301，不读 token）→ 读取 pending（缺失/损坏 40903）→ 归属校验（非本人 40302，**不消费**）
 * → GETDEL 原子一次性消费（null → 40903）→ 按 type 经 {@link BookingClient} 调 transaction-service 内部接口
 * （{@code /internal/ai/bookings**}，委托原 createBooking/cancelBooking）并原样透传 200/202 与业务异常。
 *
 * <p>不加 @Transactional（避免外层事务裹 Feign/并发链路）；不调模型、不锁座、不写业务表、不内轮询。
 */
@Slf4j
@Service
public class AiConfirmServiceImpl implements AiConfirmService {

    private static final String INVALID_TOKEN_MESSAGE = "确认已失效或已处理，请重新发起";

    private final AiPendingActionStore pendingActionStore;
    private final BookingClient bookingClient;
    private final boolean aiEnabled;

    public AiConfirmServiceImpl(AiPendingActionStore pendingActionStore,
                                BookingClient bookingClient,
                                @Value("${ktv.ai.enabled:false}") boolean aiEnabled) {
        this.pendingActionStore = pendingActionStore;
        this.bookingClient = bookingClient;
        this.aiEnabled = aiEnabled;
    }

    @Override
    public ResponseEntity<Result<?>> confirm(Long customerId, AiConfirmRequest request) {
        // 1、登录 + 参数校验（Controller 已做 @Validated，这里防御性再校验）
        if (customerId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        String token = request == null || request.getConfirmToken() == null
                ? null : request.getConfirmToken().trim();
        if (token == null || token.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "确认令牌不能为空");
        }

        // 2、AI 总开关：关闭时直接 50301，不读 token、不消费
        if (!aiEnabled) {
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }

        // 3、读取 pending（不消费）：不存在/过期/JSON 损坏 → 40903；Redis 异常 → 50301
        PendingAction pending = loadPending(token);
        if (pending == null) {
            throw new BizException(ResultCode.DUPLICATE_SUBMIT, INVALID_TOKEN_MESSAGE);
        }

        // 4、归属校验必须在 GETDEL 之前：非本人 40302 且不得删除/消费该 token
        if (!Objects.equals(pending.customerId(), customerId)) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }

        // 5、GETDEL 原子一次性消费：并发/重复确认只有一次能拿到值，其余返回 null → 40903
        PendingAction consumed = consumePending(token);
        if (consumed == null) {
            throw new BizException(ResultCode.DUPLICATE_SUBMIT, INVALID_TOKEN_MESSAGE);
        }

        // 6、按 type 经 BookingClient 调 transaction-service 内部写接口（业务异常原样抛出，不包装）
        if (AiPendingActionStore.TYPE_BOOK.equals(consumed.type())) {
            return executeBook(customerId, consumed);
        }
        if (AiPendingActionStore.TYPE_CANCEL.equals(consumed.type())) {
            return executeCancel(customerId, consumed);
        }
        throw new BizException(ResultCode.SYSTEM_ERROR, "确认类型不支持");
    }

    private ResponseEntity<Result<?>> executeBook(Long customerId, PendingAction action) {
        if (action.roomId() == null || action.setMealId() == null || action.startTime() == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "确认信息不完整");
        }
        InternalAiBookingCreateRequest request = new InternalAiBookingCreateRequest(
                customerId, String.valueOf(action.roomId()), String.valueOf(action.setMealId()), action.startTime());
        // 金额/时间/营业/冲突/归属全部由 transaction-service 现有 createBooking 重新校验；quotedAmount 仅作展示
        BookingCreateResult result = bookingClient.requireCreate(request);
        if (result.getReservationId() != null) {
            // V4 async：原样透传 202 + reservationId（前端复用 creation-status 轮询，本服务不内轮询）
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(Result.ok(BookingCreationAcceptedVO.pending(result.getReservationId())));
        }
        return ResponseEntity.ok(Result.ok(result.getBooking()));
    }

    private ResponseEntity<Result<?>> executeCancel(Long customerId, PendingAction action) {
        if (action.bookingId() == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "确认信息不完整");
        }
        bookingClient.requireCancel(action.bookingId(), new InternalAiCustomerRequest(customerId));
        return ResponseEntity.ok(Result.ok());
    }

    private PendingAction loadPending(String token) {
        try {
            return pendingActionStore.get(token);
        } catch (RuntimeException ex) {
            log.warn("AI确认读取pending异常 customerId 未知：{}", ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
    }

    private PendingAction consumePending(String token) {
        try {
            return pendingActionStore.consume(token);
        } catch (RuntimeException ex) {
            log.warn("AI确认消费pending异常：{}", ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
    }
}
