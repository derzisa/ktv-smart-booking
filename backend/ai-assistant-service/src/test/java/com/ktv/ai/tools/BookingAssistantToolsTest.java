package com.ktv.ai.tools;

import com.ktv.ai.client.BookingClient;
import com.ktv.ai.context.AttachmentCollector;
import com.ktv.ai.context.ProposalCollector;
import com.ktv.ai.model.record.storage.PendingAction;
import com.ktv.ai.model.record.tool.AvailableRoomsResult;
import com.ktv.ai.model.record.tool.BookingDetailResult;
import com.ktv.ai.model.record.tool.PackageItem;
import com.ktv.ai.model.record.tool.PackageListResult;
import com.ktv.ai.model.record.tool.PrepareBookingResult;
import com.ktv.ai.model.record.tool.PrepareCancelResult;
import com.ktv.ai.model.record.tool.StoreRoomItem;
import com.ktv.ai.model.record.tool.StoreRoomsResult;
import com.ktv.ai.model.record.tool.StoreSearchItem;
import com.ktv.ai.model.record.tool.StoreSearchResult;
import com.ktv.ai.model.vo.attachment.AiAttachment;
import com.ktv.ai.model.vo.attachment.AiStoresAttachment;
import com.ktv.ai.model.vo.client.BookingPrecheckVO;
import com.ktv.ai.model.vo.client.BookingVO;
import com.ktv.ai.model.vo.proposal.AiBookProposal;
import com.ktv.ai.model.vo.proposal.AiCancelProposal;
import com.ktv.ai.model.vo.proposal.AiProposal;
import com.ktv.ai.service.AiQueryService;
import com.ktv.ai.storage.AiPendingActionStore;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import feign.FeignException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * BookingAssistantTools 单测：7 个 @Tool（5 只读 + 2 prepare）正常/边界/异常、
 * 只读成功写附件（失败不写、holder 缺失忽略）、附件收敛（STORES 条件/最多 2 张/hint 恒 null）、
 * 参数签名不含 customerId/confirmToken、prepare* 行为保持不变。
 */
@DisplayName("BookingAssistantTools 7 工具")
class BookingAssistantToolsTest {

    private static final long CUSTOMER_ID = 7001L;

    private AiQueryService aiQueryService;
    private AiPendingActionStore pendingActionStore;
    private BookingClient bookingClient;
    private BookingAssistantTools tools;

    @BeforeEach
    void setUp() {
        aiQueryService = mock(AiQueryService.class);
        pendingActionStore = mock(AiPendingActionStore.class);
        bookingClient = mock(BookingClient.class);
        tools = new BookingAssistantTools(aiQueryService, pendingActionStore, bookingClient);
    }

    // ==================== 注解/签名约束 ====================

    @Test
    @DisplayName("恰好 7 个 @Tool（5 只读 + 2 prepare），无已砍工具；description 非空、返回 model.record.tool record、参数不含 customerId/userId/confirmToken")
    void toolAnnotationsAndSignatureConstraints() {
        List<Method> toolMethods = List.of(BookingAssistantTools.class.getDeclaredMethods()).stream()
                .filter(method -> method.isAnnotationPresent(Tool.class))
                .toList();

        assertEquals(7, toolMethods.size());
        Set<String> names = toolMethods.stream()
                .map(method -> method.getAnnotation(Tool.class).name())
                .collect(Collectors.toSet());
        assertEquals(Set.of("searchStores", "listStoreRooms", "queryPackages", "queryAvailableRooms",
                "getBookingDetail", "prepareBooking", "prepareCancel"), names);
        for (String removed : List.of("getStoreDetail", "listStorePackages", "calculateBookingPrice",
                "getRoomSchedule", "queryAvailableStartTimes", "recommendRooms")) {
            assertFalse(names.contains(removed), removed + " 应已删除");
        }

        for (Method method : toolMethods) {
            Tool tool = method.getAnnotation(Tool.class);
            assertNotNull(tool.description());
            assertFalse(tool.description().isBlank(), method.getName() + " description 不能为空");
            assertTrue(method.getReturnType().isRecord(), method.getName() + " 必须返回精简 record");
            assertEquals("com.ktv.ai.model.record.tool", method.getReturnType().getPackageName());
            for (Parameter parameter : method.getParameters()) {
                assertFalse("customerId".equalsIgnoreCase(parameter.getName()),
                        method.getName() + " 不得暴露 customerId 给模型");
                assertFalse("userId".equalsIgnoreCase(parameter.getName()),
                        method.getName() + " 不得暴露 userId 给模型");
                assertFalse("confirmToken".equalsIgnoreCase(parameter.getName()),
                        method.getName() + " 不得暴露 confirmToken 给模型");
            }
        }

        for (String name : List.of("getBookingDetail", "prepareBooking", "prepareCancel")) {
            Method method = toolMethods.stream()
                    .filter(m -> name.equals(m.getAnnotation(Tool.class).name()))
                    .findFirst().orElseThrow();
            assertTrue(hasToolContextParam(method), name + " 必须通过 ToolContext 取 customerId/holder");
        }
        for (String name : List.of("searchStores", "listStoreRooms", "queryPackages", "queryAvailableRooms")) {
            Method method = toolMethods.stream()
                    .filter(m -> name.equals(m.getAnnotation(Tool.class).name()))
                    .findFirst().orElseThrow();
            assertTrue(hasToolContextParam(method), name + " 必须接收 ToolContext（附件收集器）");
        }
        // prepare* 签名保持不变
        Method prepareBooking = toolMethods.stream()
                .filter(m -> "prepareBooking".equals(m.getAnnotation(Tool.class).name())).findFirst().orElseThrow();
        assertEquals(4, prepareBooking.getParameterCount());
        // searchStores 的 city 参数描述收紧（地级市名、不确定/仅店名不传、不要把县/区名当城市）
        Method searchStoresMethod = toolMethods.stream()
                .filter(m -> "searchStores".equals(m.getAnnotation(Tool.class).name())).findFirst().orElseThrow();
        Parameter cityParam = java.util.Arrays.stream(searchStoresMethod.getParameters())
                .filter(p -> "city".equals(p.getName())).findFirst().orElseThrow();
        String cityDesc = cityParam.getAnnotation(org.springframework.ai.tool.annotation.ToolParam.class).description();
        assertTrue(cityDesc.contains("地级市名"));
        assertTrue(cityDesc.contains("不确定或用户只说了门店名时不要传"));
        assertTrue(cityDesc.contains("不要把店名前缀里的县/区名"));
        Method prepareCancel = toolMethods.stream()
                .filter(m -> "prepareCancel".equals(m.getAnnotation(Tool.class).name())).findFirst().orElseThrow();
        assertEquals(2, prepareCancel.getParameterCount());
        // queryPackages 合并参数：storeId? + roomTypeId? + ToolContext
        Method queryPackages = toolMethods.stream()
                .filter(m -> "queryPackages".equals(m.getAnnotation(Tool.class).name())).findFirst().orElseThrow();
        assertEquals(3, queryPackages.getParameterCount());
    }

    // ==================== prepareBooking / prepareCancel ====================

    @Test
    @DisplayName("prepareBooking 成功：预检 + 写 pending（BOOK）+ 写 holder（BOOK proposal）；模型结果不含 confirmToken、不写附件")
    void prepareBookingSuccessWritesPendingAndHolder() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 23, 20, 0);
        when(aiQueryService.precheckBooking(CUSTOMER_ID, 2001L, 4001L, start)).thenReturn(precheck(start));
        ProposalCollector holder = new ProposalCollector();
        AttachmentCollector attachments = new AttachmentCollector();

        PrepareBookingResult result = tools.prepareBooking("2001", "4001", "2026-12-23T20:00:00",
                context(CUSTOMER_ID, holder, attachments));

        assertTrue(result.prepared());
        assertEquals("BOOK", result.type());
        assertEquals("测试门店", result.storeName());
        assertEquals("V01", result.roomName());
        assertEquals("小包", result.roomTypeName());
        assertEquals("测试套餐", result.setMealName());
        assertEquals(start, result.startTime());
        assertEquals(start.plusMinutes(120), result.endTime());
        assertEquals(120, result.durationMinutes());
        assertEquals(12800L, result.payableAmount());
        assertNotNull(result.notice());
        assertNull(result.error());

        ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<PendingAction> actionCaptor =
                ArgumentCaptor.forClass(PendingAction.class);
        verify(pendingActionStore).save(tokenCaptor.capture(), actionCaptor.capture());
        String token = tokenCaptor.getValue();
        assertNotNull(token);
        assertFalse(token.isBlank());
        PendingAction action = actionCaptor.getValue();
        assertEquals("BOOK", action.type());
        assertEquals(CUSTOMER_ID, action.customerId());
        assertEquals(2001L, action.roomId());
        assertEquals(4001L, action.setMealId());
        assertEquals(start, action.startTime());
        assertEquals(12800L, action.quotedAmount());
        assertNotNull(action.expiresAt());

        AiProposal proposal = holder.get();
        assertNotNull(proposal);
        assertTrue(proposal instanceof AiBookProposal);
        AiBookProposal book = (AiBookProposal) proposal;
        assertEquals("BOOK", book.getType());
        assertEquals(token, book.getConfirmToken());
        assertEquals(action.expiresAt(), book.getExpiresAt());
        assertEquals("测试门店", book.getSummary().getStoreName());
        assertEquals("V01", book.getSummary().getRoomName());
        assertEquals("小包", book.getSummary().getRoomTypeName());
        assertEquals("测试套餐", book.getSummary().getSetMealName());
        assertEquals(start, book.getSummary().getStartTime());
        assertEquals(start.plusMinutes(120), book.getSummary().getEndTime());
        assertEquals(120, book.getSummary().getDurationMinutes());
        assertEquals(12800L, book.getSummary().getPayableAmount());

        String resultJson = JsonMapper.builder().build().writeValueAsString(result);
        assertFalse(resultJson.contains(token), "模型工具结果不得包含 confirmToken");
        assertTrue(attachments.list().isEmpty(), "prepare* 不写只读附件");
    }

    @Test
    @DisplayName("prepareBooking：预检失败（40901）/holder 缺失（50001）/customerId 缺失（40101）均不写 pending/holder")
    void prepareBookingFailuresDoNotWritePendingOrHolder() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 23, 20, 0);
        when(aiQueryService.precheckBooking(CUSTOMER_ID, 2001L, 4001L, start))
                .thenThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT));
        ProposalCollector holder = new ProposalCollector();

        PrepareBookingResult conflict = tools.prepareBooking("2001", "4001", "2026-12-23T20:00:00",
                context(CUSTOMER_ID, holder));
        assertFalse(conflict.prepared());
        assertEquals(40901, conflict.error().code());
        assertNull(holder.get());
        verifyNoInteractions(pendingActionStore);

        PrepareBookingResult noHolder = tools.prepareBooking("2001", "4001", "2026-12-23T20:00:00",
                new ToolContext(Map.of(BookingAssistantTools.CTX_CUSTOMER_ID, CUSTOMER_ID)));
        assertFalse(noHolder.prepared());
        assertEquals(50001, noHolder.error().code());
        verifyNoInteractions(pendingActionStore);

        PrepareBookingResult noCustomer = tools.prepareBooking("2001", "4001", "2026-12-23T20:00:00",
                new ToolContext(Map.of(BookingAssistantTools.CTX_PROPOSAL_HOLDER, new ProposalCollector())));
        assertFalse(noCustomer.prepared());
        assertEquals(40101, noCustomer.error().code());
        verifyNoInteractions(pendingActionStore);
    }

    @Test
    @DisplayName("prepareCancel 成功：校验归属与状态，写 pending（CANCEL）+ holder（CANCEL proposal）；模型结果不含 token")
    void prepareCancelSuccessWritesPendingAndHolder() {
        BookingVO booking = bookingVO(9001L, "PENDING_PAYMENT");
        when(bookingClient.requireGetMyBooking(9001L, CUSTOMER_ID)).thenReturn(booking);
        ProposalCollector holder = new ProposalCollector();

        PrepareCancelResult result = tools.prepareCancel("9001", context(CUSTOMER_ID, holder));

        assertTrue(result.prepared());
        assertEquals("CANCEL", result.type());
        assertEquals(9001L, result.bookingId());
        assertEquals("BK9001", result.bookingNo());
        assertEquals("测试门店", result.storeName());
        assertEquals("V01", result.roomName());
        assertEquals(booking.getStartTime(), result.startTime());
        assertEquals("PENDING_PAYMENT", result.bookingStatus());
        assertNotNull(result.notice());
        assertNull(result.error());

        ArgumentCaptor<String> tokenCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<PendingAction> actionCaptor =
                ArgumentCaptor.forClass(PendingAction.class);
        verify(pendingActionStore).save(tokenCaptor.capture(), actionCaptor.capture());
        String token = tokenCaptor.getValue();
        PendingAction action = actionCaptor.getValue();
        assertEquals("CANCEL", action.type());
        assertEquals(CUSTOMER_ID, action.customerId());
        assertEquals(9001L, action.bookingId());
        assertEquals("BK9001", action.bookingNo());
        assertNotNull(action.expiresAt());

        AiProposal proposal = holder.get();
        assertNotNull(proposal);
        assertTrue(proposal instanceof AiCancelProposal);
        AiCancelProposal cancel = (AiCancelProposal) proposal;
        assertEquals("CANCEL", cancel.getType());
        assertEquals(token, cancel.getConfirmToken());
        assertEquals(action.expiresAt(), cancel.getExpiresAt());
        assertEquals(9001L, cancel.getSummary().getBookingId());
        assertEquals("BK9001", cancel.getSummary().getBookingNo());
        assertEquals("测试门店", cancel.getSummary().getStoreName());
        assertEquals("V01", cancel.getSummary().getRoomName());
        assertEquals(booking.getStartTime(), cancel.getSummary().getStartTime());
        assertEquals("PENDING_PAYMENT", cancel.getSummary().getBookingStatus());

        String resultJson = JsonMapper.builder().build().writeValueAsString(result);
        assertFalse(resultJson.contains(token), "模型工具结果不得包含 confirmToken");
    }

    @Test
    @DisplayName("prepareCancel：状态不允许（40902）/不存在（40401）/非本人（40302）/holder 缺失（50001）均不写 pending")
    void prepareCancelFailuresDoNotWritePending() {
        ProposalCollector holder = new ProposalCollector();
        when(bookingClient.requireGetMyBooking(9001L, CUSTOMER_ID)).thenReturn(bookingVO(9001L, "EXPIRED"));

        PrepareCancelResult badStatus = tools.prepareCancel("9001", context(CUSTOMER_ID, holder));
        assertFalse(badStatus.prepared());
        assertEquals(40902, badStatus.error().code());
        assertNull(holder.get());

        when(bookingClient.requireGetMyBooking(9002L, CUSTOMER_ID))
                .thenThrow(new BizException(ResultCode.NOT_FOUND));
        PrepareCancelResult notFound = tools.prepareCancel("9002", context(CUSTOMER_ID, holder));
        assertEquals(40401, notFound.error().code());

        when(bookingClient.requireGetMyBooking(9003L, CUSTOMER_ID))
                .thenThrow(new BizException(ResultCode.DATA_SCOPE_DENIED));
        PrepareCancelResult denied = tools.prepareCancel("9003", context(CUSTOMER_ID, holder));
        assertEquals(40302, denied.error().code());

        PrepareCancelResult noHolder = tools.prepareCancel("9001",
                new ToolContext(Map.of(BookingAssistantTools.CTX_CUSTOMER_ID, CUSTOMER_ID)));
        assertEquals(50001, noHolder.error().code());

        verifyNoInteractions(pendingActionStore);
        verify(pendingActionStore, never()).save(any(), any());
    }

    // ==================== searchStores（附件 STORES，hint 恒 null） ====================

    @Test
    @DisplayName("searchStores：成功写附件 STORES（≥3 家保留；hint 恒 null，模型结果仍带 total/truncated/hint）；异常转结构化 error 不写附件")
    void searchStoresSuccessWritesAttachmentWithNullHint() {
        List<StoreSearchItem> items = new ArrayList<>();
        for (long i = 1; i <= 23; i++) {
            items.add(new StoreSearchItem(1000L + i, "门店" + i, "杭州市", "西湖区", "路" + i,
                    "0571-0000" + i, LocalTime.of(10, 0), LocalTime.of(2, 0), "OPEN"));
        }
        StoreSearchResult ok = new StoreSearchResult(items, 23, false, "模型可见提示", null);
        when(aiQueryService.searchStores("杭州", "西湖")).thenReturn(ok);
        AttachmentCollector attachments = new AttachmentCollector();

        assertSame(ok, tools.searchStores("杭州", "西湖", context(attachments)));
        assertEquals(1, attachments.list().size());
        AiStoresAttachment stores = (AiStoresAttachment) attachments.list().get(0);
        assertEquals("STORES", stores.getType());
        assertNull(stores.getHint(), "附件 hint 恒 null");
        assertEquals(23, stores.getTotal());
        assertEquals(23, stores.getStores().size());
        assertEquals("模型可见提示", ok.hint(), "模型结果仍保留 hint");

        when(aiQueryService.searchStores("杭州", "西湖"))
                .thenThrow(new BizException(ResultCode.SYSTEM_ERROR, "读取门店列表失败"));
        AttachmentCollector errorAttachments = new AttachmentCollector();
        StoreSearchResult bizError = tools.searchStores("杭州", "西湖", context(errorAttachments));
        assertTrue(bizError.stores().isEmpty());
        assertEquals(50001, bizError.error().code());
        assertEquals("读取门店列表失败", bizError.error().message());
        assertTrue(errorAttachments.list().isEmpty(), "失败不写附件");

        when(aiQueryService.searchStores(any(), any())).thenThrow(mock(FeignException.class));
        StoreSearchResult feignError = tools.searchStores("杭州", "西湖", null);
        assertEquals(50001, feignError.error().code());
        assertEquals("查询失败，请稍后重试", feignError.error().message());
    }

    // ==================== listStoreRooms ====================

    @Test
    @DisplayName("listStoreRooms：成功写附件 ROOMS(mode=LIST，无 available)；参数非法/40905 转结构化 error 不写附件")
    void listStoreRoomsSuccessAndErrors() {
        StoreRoomsResult ok = new StoreRoomsResult(1001L, "西湖店", LocalTime.of(10, 0), LocalTime.of(2, 0),
                List.of(new StoreRoomItem(2001L, "V01", 3001L, "小包", 2, 4, "ENABLED")), null);
        when(aiQueryService.listStoreRooms(1001L, null)).thenReturn(ok);
        when(aiQueryService.listStoreRooms(1001L, 3001L)).thenReturn(ok);
        AttachmentCollector attachments = new AttachmentCollector();

        assertSame(ok, tools.listStoreRooms("1001", null, context(attachments)));
        assertEquals(1, attachments.list().size());
        assertEquals("ROOMS", attachments.list().get(0).getType());
        assertSame(ok, tools.listStoreRooms(" 1001 ", "  ", context(attachments)));
        assertSame(ok, tools.listStoreRooms("1001", "3001", context(attachments)));

        AttachmentCollector badAttachments = new AttachmentCollector();
        assertEquals(40001, tools.listStoreRooms("abc", null, context(badAttachments)).error().code());
        assertEquals(40001, tools.listStoreRooms("1001", "abc", context(badAttachments)).error().code());

        when(aiQueryService.listStoreRooms(9999L, null)).thenThrow(new BizException(ResultCode.STORE_NOT_OPEN));
        StoreRoomsResult closed = tools.listStoreRooms("9999", null, context(badAttachments));
        assertEquals(40905, closed.error().code());
        assertTrue(badAttachments.list().isEmpty());
    }

    // ==================== queryPackages（合并 storeId?/roomTypeId?） ====================

    @Test
    @DisplayName("queryPackages：storeId/roomTypeId 可选解析并写附件 PACKAGES；非法ID/业务异常不写附件")
    void queryPackagesMergedParamsAndAttachment() {
        PackageListResult ok = new PackageListResult("西湖店",
                List.of(new PackageItem(4001L, "2小时套餐", 5900L, 120, List.of("3001"))), null);
        when(aiQueryService.queryPackages(null, null)).thenReturn(ok);
        when(aiQueryService.queryPackages(1001L, null)).thenReturn(ok);
        when(aiQueryService.queryPackages(1001L, 3001L)).thenReturn(ok);
        AttachmentCollector attachments = new AttachmentCollector();

        assertSame(ok, tools.queryPackages(null, null, context(attachments)));
        assertSame(ok, tools.queryPackages("  ", "  ", context(attachments)));
        assertSame(ok, tools.queryPackages("1001", null, context(attachments)));
        assertSame(ok, tools.queryPackages("1001", "3001", context(attachments)));
        assertEquals(1, attachments.list().size());
        assertEquals("PACKAGES", attachments.list().get(0).getType());

        AttachmentCollector badAttachments = new AttachmentCollector();
        assertEquals(40001, tools.queryPackages("abc", null, context(badAttachments)).error().code());
        assertEquals("门店ID必须为数字", tools.queryPackages("abc", null, context(badAttachments)).error().message());
        assertEquals(40001, tools.queryPackages("1001", "abc", context(badAttachments)).error().code());
        assertEquals("房型ID必须为数字", tools.queryPackages("1001", "abc", context(badAttachments)).error().message());

        when(aiQueryService.queryPackages(4001L, null))
                .thenThrow(new BizException(ResultCode.SYSTEM_ERROR, "读取套餐列表失败"));
        PackageListResult bizError = tools.queryPackages("4001", null, context(badAttachments));
        assertEquals(50001, bizError.error().code());
        assertEquals("读取套餐列表失败", bizError.error().message());
        assertTrue(badAttachments.list().isEmpty());
    }

    // ==================== queryAvailableRooms ====================

    @Test
    @DisplayName("queryAvailableRooms：解析数字ID与 ISO 本地/带偏移时间并调用 service，成功写附件 ROOMS(AVAILABILITY)")
    void queryAvailableRoomsParsesArgs() {
        AvailableRoomsResult ok = new AvailableRoomsResult("测试门店", null, null, 120, 0, 0, List.of(), null);
        when(aiQueryService.queryAvailableRooms(eq(1001L), eq(LocalDateTime.of(2026, 12, 23, 20, 0)), eq(120), eq(4)))
                .thenReturn(ok);
        AttachmentCollector attachments = new AttachmentCollector();

        assertSame(ok, tools.queryAvailableRooms("1001", "2026-12-23T20:00:00", 120, 4, context(attachments)));
        assertSame(ok, tools.queryAvailableRooms(" 1001 ", "2026-12-23T20:00:00+08:00", 120, 4, context(attachments)));
        verify(aiQueryService, org.mockito.Mockito.times(2))
                .queryAvailableRooms(eq(1001L), eq(LocalDateTime.of(2026, 12, 23, 20, 0)), eq(120), eq(4));
        assertEquals(1, attachments.list().size());
        assertEquals("ROOMS", attachments.list().get(0).getType());
    }

    @Test
    @DisplayName("queryAvailableRooms：参数非法（非数字/<=0/时间格式/时长空）与业务异常均转结构化 error 且不写附件")
    void queryAvailableRoomsErrors() {
        AttachmentCollector attachments = new AttachmentCollector();
        AvailableRoomsResult badId = tools.queryAvailableRooms("abc", "2026-12-23T20:00:00", 120, null,
                context(attachments));
        assertEquals(40001, badId.error().code());
        assertEquals("门店ID必须为数字", badId.error().message());

        AvailableRoomsResult zeroId = tools.queryAvailableRooms("0", "2026-12-23T20:00:00", 120, null,
                context(attachments));
        assertEquals(40001, zeroId.error().code());
        assertEquals("门店ID必须为正整数", zeroId.error().message());

        AvailableRoomsResult badTime = tools.queryAvailableRooms("1001", "not-a-time", 120, null,
                context(attachments));
        assertEquals(40001, badTime.error().code());
        assertTrue(badTime.error().message().contains("开始时间格式错误"));

        AvailableRoomsResult nullDuration = tools.queryAvailableRooms("1001", "2026-12-23T20:00:00", null, null,
                context(attachments));
        assertEquals(40001, nullDuration.error().code());
        assertEquals("时长不能为空", nullDuration.error().message());

        verifyNoInteractions(aiQueryService);
        assertTrue(attachments.list().isEmpty());

        when(aiQueryService.queryAvailableRooms(any(), any(), anyInt(), any()))
                .thenThrow(new BizException(ResultCode.STORE_NOT_OPEN));
        AvailableRoomsResult bizError = tools.queryAvailableRooms("1001", "2026-12-23T20:00:00", 120, null,
                context(attachments));
        assertEquals(40905, bizError.error().code());
        assertEquals("门店未营业", bizError.error().message());
        assertTrue(bizError.rooms().isEmpty());
        assertTrue(attachments.list().isEmpty());
    }

    // ==================== getBookingDetail ====================

    @Test
    @DisplayName("getBookingDetail：传 bookingId/status/limit 透传并写附件 BOOKINGS；空白 bookingId 视为不传")
    void getBookingDetailSuccess() {
        BookingDetailResult ok = new BookingDetailResult(List.of(), 1, null);
        when(aiQueryService.getBookingDetail(CUSTOMER_ID, 9001L, null, null)).thenReturn(ok);
        when(aiQueryService.getBookingDetail(CUSTOMER_ID, null, null, null)).thenReturn(ok);
        when(aiQueryService.getBookingDetail(CUSTOMER_ID, null, "PENDING_PAYMENT", 8)).thenReturn(ok);
        AttachmentCollector attachments = new AttachmentCollector();

        assertSame(ok, tools.getBookingDetail("9001", null, null, context(CUSTOMER_ID, attachments)));
        assertSame(ok, tools.getBookingDetail(null, null, null, context(CUSTOMER_ID, attachments)));
        assertSame(ok, tools.getBookingDetail("  ", null, null, context(CUSTOMER_ID, attachments)));
        assertSame(ok, tools.getBookingDetail(null, "PENDING_PAYMENT", 8, context(CUSTOMER_ID, attachments)));
        verify(aiQueryService).getBookingDetail(CUSTOMER_ID, 9001L, null, null);
        verify(aiQueryService, org.mockito.Mockito.times(2)).getBookingDetail(CUSTOMER_ID, null, null, null);
        verify(aiQueryService).getBookingDetail(CUSTOMER_ID, null, "PENDING_PAYMENT", 8);
        assertEquals(1, attachments.list().size());
        assertEquals("BOOKINGS", attachments.list().get(0).getType());
    }

    @Test
    @DisplayName("getBookingDetail：非法 bookingId 40001、缺 customerId 40101、他人预约 40302 均转结构化 error 不写附件")
    void getBookingDetailErrors() {
        AttachmentCollector attachments = new AttachmentCollector();
        BookingDetailResult badId = tools.getBookingDetail("abc", null, null, context(CUSTOMER_ID, attachments));
        assertEquals(40001, badId.error().code());
        assertEquals("预约ID必须为数字", badId.error().message());
        assertTrue(badId.bookings().isEmpty());

        BookingDetailResult noCustomer = tools.getBookingDetail("9001", null, null, new ToolContext(Map.of()));
        assertEquals(40101, noCustomer.error().code());

        when(aiQueryService.getBookingDetail(CUSTOMER_ID, 9001L, null, null))
                .thenThrow(new BizException(ResultCode.DATA_SCOPE_DENIED));
        BookingDetailResult denied = tools.getBookingDetail("9001", null, null, context(CUSTOMER_ID, attachments));
        assertEquals(40302, denied.error().code());
        assertEquals("越权访问", denied.error().message());
        assertTrue(attachments.list().isEmpty());
    }

    // ==================== 附件收敛（工具联动） ====================

    @Test
    @DisplayName("附件收敛：1 家门店 + 主结果卡 → [STORES, 主结果卡]；多店 + 主结果卡 → 只留主结果卡；多店无主结果 → [STORES]；2 家无主结果 → 无附件")
    void attachmentConvergenceThroughTools() {
        StoreSearchResult one = new StoreSearchResult(List.of(storeItem(1001L, "西湖店")), 1, false, null, null);
        List<StoreSearchItem> manyItems = new ArrayList<>();
        for (long i = 1; i <= 23; i++) {
            manyItems.add(storeItem(1000L + i, "门店" + i));
        }
        StoreSearchResult many = new StoreSearchResult(manyItems, 23, false, null, null);
        StoreSearchResult two = new StoreSearchResult(List.of(storeItem(1001L, "店A"), storeItem(1002L, "店B")),
                2, false, null, null);
        StoreRoomsResult rooms = new StoreRoomsResult(1001L, "西湖店", null, null, List.of(), null);

        when(aiQueryService.searchStores("杭州", "西湖")).thenReturn(one);
        when(aiQueryService.searchStores("杭州", null)).thenReturn(many);
        when(aiQueryService.searchStores("宁波", null)).thenReturn(two);
        when(aiQueryService.listStoreRooms(1001L, null)).thenReturn(rooms);

        AttachmentCollector singleWithMain = new AttachmentCollector();
        tools.searchStores("杭州", "西湖", context(singleWithMain));
        tools.listStoreRooms("1001", null, context(singleWithMain));
        assertEquals(List.of("STORES", "ROOMS"), singleWithMain.list().stream().map(AiAttachment::getType).toList());

        AttachmentCollector manyWithMain = new AttachmentCollector();
        tools.searchStores("杭州", null, context(manyWithMain));
        tools.listStoreRooms("1001", null, context(manyWithMain));
        assertEquals(List.of("ROOMS"), manyWithMain.list().stream().map(AiAttachment::getType).toList());

        AttachmentCollector manyOnly = new AttachmentCollector();
        tools.searchStores("杭州", null, context(manyOnly));
        assertEquals(List.of("STORES"), manyOnly.list().stream().map(AiAttachment::getType).toList());
        assertEquals(23, ((AiStoresAttachment) manyOnly.list().get(0)).getStores().size());

        AttachmentCollector twoOnly = new AttachmentCollector();
        tools.searchStores("宁波", null, context(twoOnly));
        assertTrue(twoOnly.list().isEmpty());
    }

    // ==================== helpers ====================

    private static StoreSearchItem storeItem(long id, String name) {
        return new StoreSearchItem(id, name, "杭州市", "西湖区", "文三路1号", "0571-88888888",
                LocalTime.of(10, 0), LocalTime.of(2, 0), "OPEN");
    }

    private static boolean hasToolContextParam(Method method) {
        for (Parameter parameter : method.getParameters()) {
            if (parameter.getType() == ToolContext.class) {
                return true;
            }
        }
        return false;
    }

    private static ToolContext context(AttachmentCollector attachments) {
        return new ToolContext(Map.of(BookingAssistantTools.CTX_ATTACHMENT_HOLDER, attachments));
    }

    private static ToolContext context(Object customerId, AttachmentCollector attachments) {
        return new ToolContext(Map.of(
                BookingAssistantTools.CTX_CUSTOMER_ID, customerId,
                BookingAssistantTools.CTX_ATTACHMENT_HOLDER, attachments));
    }

    private static ToolContext context(Object customerId, ProposalCollector holder) {
        return new ToolContext(Map.of(
                BookingAssistantTools.CTX_CUSTOMER_ID, customerId,
                BookingAssistantTools.CTX_PROPOSAL_HOLDER, holder));
    }

    private static ToolContext context(Object customerId, ProposalCollector holder, AttachmentCollector attachments) {
        return new ToolContext(Map.of(
                BookingAssistantTools.CTX_CUSTOMER_ID, customerId,
                BookingAssistantTools.CTX_PROPOSAL_HOLDER, holder,
                BookingAssistantTools.CTX_ATTACHMENT_HOLDER, attachments));
    }

    private static BookingPrecheckVO precheck(LocalDateTime start) {
        return BookingPrecheckVO.builder()
                .storeId(1001L).storeName("测试门店")
                .roomId(2001L).roomName("V01")
                .roomTypeId(3001L).roomTypeName("小包")
                .setMealId(4001L).setMealName("测试套餐")
                .startTime(start).endTime(start.plusMinutes(120))
                .durationMinutes(120).payableAmount(12800L)
                .build();
    }

    private static BookingVO bookingVO(long bookingId, String status) {
        BookingVO vo = new BookingVO();
        vo.setBookingId(bookingId);
        vo.setBookingNo("BK" + bookingId);
        vo.setCustomerId(CUSTOMER_ID);
        vo.setStoreName("测试门店");
        vo.setRoomName("V01");
        vo.setRoomTypeName("小包");
        vo.setSetMealName("测试套餐");
        LocalDateTime start = LocalDateTime.of(2026, 12, 23, 20, 0);
        vo.setStartTime(start);
        vo.setEndTime(start.plusMinutes(120));
        vo.setBookingStatus(status);
        vo.setPaymentStatus("PENDING_PAYMENT");
        vo.setPackagePrice(12800L);
        return vo;
    }
}
