package com.ktv.ai.service.impl;

import com.ktv.ai.client.BookingClient;
import com.ktv.ai.model.dto.chat.AiConfirmRequest;
import com.ktv.ai.model.dto.client.InternalAiBookingCreateRequest;
import com.ktv.ai.model.dto.client.InternalAiCustomerRequest;
import com.ktv.ai.model.record.storage.PendingAction;
import com.ktv.ai.model.vo.client.BookingCreateResult;
import com.ktv.ai.model.vo.client.BookingCreationAcceptedVO;
import com.ktv.ai.model.vo.client.BookingCreatedVO;
import com.ktv.ai.storage.AiPendingActionStore;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AiConfirmServiceImpl 单测：BOOK sync 200 / async 202、CANCEL data=null、归属 40302 不消费、
 * GETDEL 一次性（重复 40903）、开关 50301、Redis 异常 50301、下游业务异常原样透传（经 BookingClient）。
 */
@DisplayName("AiConfirmServiceImpl 两阶段确认执行")
class AiConfirmServiceImplTest {

    private static final long CUSTOMER_ID = 7001L;
    private static final long OTHER_CUSTOMER_ID = 7002L;
    private static final String TOKEN = "tok-1";
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 23, 20, 0);
    private static final LocalDateTime EXPIRES = LocalDateTime.of(2026, 12, 22, 2, 30, 0);

    private AiPendingActionStore pendingActionStore;
    private BookingClient bookingClient;
    private AiConfirmServiceImpl service;

    @BeforeEach
    void setUp() {
        pendingActionStore = mock(AiPendingActionStore.class);
        bookingClient = mock(BookingClient.class);
        service = new AiConfirmServiceImpl(pendingActionStore, bookingClient, true);
    }

    // ==================== BOOK / CANCEL 成功路径 ====================

    @Test
    @DisplayName("BOOK sync：200 + BookingCreatedVO；先 get 校验归属再 GETDEL 消费，拼内部请求调 BookingClient.requireCreate")
    void bookSyncReturns200BookingCreated() {
        PendingAction pending = bookPending(CUSTOMER_ID);
        when(pendingActionStore.get(TOKEN)).thenReturn(pending);
        when(pendingActionStore.consume(TOKEN)).thenReturn(pending);
        BookingCreatedVO vo = BookingCreatedVO.builder().bookingId(1001L).bookingNo("BK1001").build();
        when(bookingClient.requireCreate(any(InternalAiBookingCreateRequest.class)))
                .thenReturn(BookingCreateResult.sync(vo));

        ResponseEntity<Result<?>> response = service.confirm(CUSTOMER_ID, request(TOKEN));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(0, response.getBody().getCode());
        assertSame(vo, response.getBody().getData());

        ArgumentCaptor<InternalAiBookingCreateRequest> reqCaptor =
                ArgumentCaptor.forClass(InternalAiBookingCreateRequest.class);
        verify(bookingClient).requireCreate(reqCaptor.capture());
        InternalAiBookingCreateRequest req = reqCaptor.getValue();
        assertEquals(CUSTOMER_ID, req.getCustomerId());
        assertEquals("2001", req.getRoomId());
        assertEquals("4001", req.getSetMealId());
        assertEquals(START, req.getStartTime());

        InOrder order = inOrder(pendingActionStore, bookingClient);
        order.verify(pendingActionStore).get(TOKEN);
        order.verify(pendingActionStore).consume(TOKEN);
        order.verify(bookingClient).requireCreate(any(InternalAiBookingCreateRequest.class));
        verify(bookingClient, never()).requireCancel(anyLong(), any());
    }

    @Test
    @DisplayName("BOOK async：202 + BookingCreationAcceptedVO.pending(reservationId)，不内轮询")
    void bookAsyncReturns202Accepted() {
        PendingAction pending = bookPending(CUSTOMER_ID);
        when(pendingActionStore.get(TOKEN)).thenReturn(pending);
        when(pendingActionStore.consume(TOKEN)).thenReturn(pending);
        when(bookingClient.requireCreate(any(InternalAiBookingCreateRequest.class)))
                .thenReturn(BookingCreateResult.accepted("9001"));

        ResponseEntity<Result<?>> response = service.confirm(CUSTOMER_ID, request(TOKEN));

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertEquals(0, response.getBody().getCode());
        BookingCreationAcceptedVO data =
                assertInstanceOf(BookingCreationAcceptedVO.class, response.getBody().getData());
        assertEquals("9001", data.getReservationId());
        assertEquals("PENDING", data.getStatus());
    }

    @Test
    @DisplayName("CANCEL：200 + data=null，调 BookingClient.requireCancel(bookingId, {customerId})，不调 create")
    void cancelReturns200DataNull() {
        PendingAction pending = PendingAction.cancel(
                CUSTOMER_ID, 9001L, "BK9001", EXPIRES);
        when(pendingActionStore.get(TOKEN)).thenReturn(pending);
        when(pendingActionStore.consume(TOKEN)).thenReturn(pending);

        ResponseEntity<Result<?>> response = service.confirm(CUSTOMER_ID, request(TOKEN));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(0, response.getBody().getCode());
        assertNull(response.getBody().getData());
        ArgumentCaptor<InternalAiCustomerRequest> reqCaptor =
                ArgumentCaptor.forClass(InternalAiCustomerRequest.class);
        verify(bookingClient).requireCancel(eq(9001L), reqCaptor.capture());
        assertEquals(CUSTOMER_ID, reqCaptor.getValue().getCustomerId());
        verify(bookingClient, never()).requireCreate(any());
    }

    // ==================== 参数 / 登录 / 开关 ====================

    @Test
    @DisplayName("参数/登录校验：token 空白 40001、customerId 空 40101，不读 Redis/不调业务")
    void invalidParamOrLoginRejected() {
        BizException blank = assertThrows(BizException.class, () -> service.confirm(CUSTOMER_ID, request("  ")));
        assertEquals(ResultCode.PARAM_ERROR, blank.getResultCode());
        BizException nullRequest = assertThrows(BizException.class, () -> service.confirm(CUSTOMER_ID, null));
        assertEquals(ResultCode.PARAM_ERROR, nullRequest.getResultCode());
        BizException noLogin = assertThrows(BizException.class, () -> service.confirm(null, request(TOKEN)));
        assertEquals(ResultCode.UNAUTHORIZED, noLogin.getResultCode());
        verifyNoInteractions(pendingActionStore, bookingClient);
    }

    @Test
    @DisplayName("开关关闭：50301，不读 token、不调业务")
    void disabledReturns50301WithoutReadingToken() {
        AiConfirmServiceImpl disabled = new AiConfirmServiceImpl(pendingActionStore, bookingClient, false);

        BizException ex = assertThrows(BizException.class,
                () -> disabled.confirm(CUSTOMER_ID, request(TOKEN)));

        assertEquals(ResultCode.AI_UNAVAILABLE, ex.getResultCode());
        verifyNoInteractions(pendingActionStore, bookingClient);
    }

    // ==================== 失效 / 归属 / 重复 ====================

    @Test
    @DisplayName("token 不存在/过期/损坏：40903，不消费、不调业务")
    void missingOrCorruptPendingReturns40903() {
        when(pendingActionStore.get(TOKEN)).thenReturn(null);

        BizException ex = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));

        assertEquals(ResultCode.DUPLICATE_SUBMIT, ex.getResultCode());
        assertEquals("确认已失效或已处理，请重新发起", ex.getMessage());
        verify(pendingActionStore, never()).consume(any());
        verifyNoInteractions(bookingClient);
    }

    @Test
    @DisplayName("他人 token：40302 且不消费（GETDEL 不调用）；随后本人仍可确认成功")
    void otherCustomersTokenForbiddenAndNotConsumed() {
        PendingAction otherPending = bookPending(OTHER_CUSTOMER_ID);
        when(pendingActionStore.get(TOKEN)).thenReturn(otherPending);

        BizException denied = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());
        verify(pendingActionStore, never()).consume(any());
        verifyNoInteractions(bookingClient);

        // 模拟同一 token 仍有效：本人随后确认成功（证明上一步未消费）
        PendingAction ownPending = bookPending(CUSTOMER_ID);
        when(pendingActionStore.get(TOKEN)).thenReturn(ownPending);
        when(pendingActionStore.consume(TOKEN)).thenReturn(ownPending);
        BookingCreatedVO vo = BookingCreatedVO.builder().bookingId(1001L).build();
        when(bookingClient.requireCreate(any(InternalAiBookingCreateRequest.class)))
                .thenReturn(BookingCreateResult.sync(vo));

        ResponseEntity<Result<?>> response = service.confirm(CUSTOMER_ID, request(TOKEN));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(pendingActionStore).consume(TOKEN);
    }

    @Test
    @DisplayName("重复/并发确认：GETDEL 返回 null → 40903，不调业务")
    void duplicateConsumeReturns40903() {
        PendingAction pending = bookPending(CUSTOMER_ID);
        when(pendingActionStore.get(TOKEN)).thenReturn(pending);
        when(pendingActionStore.consume(TOKEN)).thenReturn(null);

        BizException ex = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));

        assertEquals(ResultCode.DUPLICATE_SUBMIT, ex.getResultCode());
        assertEquals("确认已失效或已处理，请重新发起", ex.getMessage());
        verifyNoInteractions(bookingClient);
    }

    // ==================== Redis 异常 / 业务异常透传 ====================

    @Test
    @DisplayName("Redis 异常：get/consume 均映射 50301，不调业务")
    void redisErrorsReturn50301() {
        when(pendingActionStore.get(TOKEN)).thenThrow(new RuntimeException("redis down"));
        BizException readError = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));
        assertEquals(ResultCode.AI_UNAVAILABLE, readError.getResultCode());
        verifyNoInteractions(bookingClient);

        PendingAction pending = bookPending(CUSTOMER_ID);
        doReturn(pending).when(pendingActionStore).get(TOKEN);
        when(pendingActionStore.consume(TOKEN)).thenThrow(new RuntimeException("redis down"));
        BizException consumeError = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));
        assertEquals(ResultCode.AI_UNAVAILABLE, consumeError.getResultCode());
        verifyNoInteractions(bookingClient);
    }

    @Test
    @DisplayName("下游业务异常原样透传：requireCreate 40901/40902、requireCancel 40302/40902")
    void businessExceptionsPropagateUnchanged() {
        PendingAction book = bookPending(CUSTOMER_ID);
        when(pendingActionStore.get(TOKEN)).thenReturn(book);
        when(pendingActionStore.consume(TOKEN)).thenReturn(book);
        when(bookingClient.requireCreate(any(InternalAiBookingCreateRequest.class)))
                .thenThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT));
        BizException conflict = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));
        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, conflict.getResultCode());

        when(bookingClient.requireCreate(any(InternalAiBookingCreateRequest.class)))
                .thenThrow(new BizException(ResultCode.STATUS_NOT_ALLOWED));
        BizException status = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));
        assertEquals(ResultCode.STATUS_NOT_ALLOWED, status.getResultCode());

        PendingAction cancel = PendingAction.cancel(
                CUSTOMER_ID, 9001L, "BK9001", EXPIRES);
        when(pendingActionStore.get(TOKEN)).thenReturn(cancel);
        when(pendingActionStore.consume(TOKEN)).thenReturn(cancel);
        doThrow(new BizException(ResultCode.DATA_SCOPE_DENIED))
                .when(bookingClient).requireCancel(eq(9001L), any(InternalAiCustomerRequest.class));
        BizException cancelDenied = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, cancelDenied.getResultCode());

        doThrow(new BizException(ResultCode.STATUS_NOT_ALLOWED))
                .when(bookingClient).requireCancel(eq(9001L), any(InternalAiCustomerRequest.class));
        BizException cancelStatus = assertThrows(BizException.class,
                () -> service.confirm(CUSTOMER_ID, request(TOKEN)));
        assertEquals(ResultCode.STATUS_NOT_ALLOWED, cancelStatus.getResultCode());
    }

    // ==================== helpers ====================

    private static PendingAction bookPending(long customerId) {
        return PendingAction.book(
                customerId, 2001L, 4001L, START, 12800L, EXPIRES);
    }

    private static AiConfirmRequest request(String token) {
        AiConfirmRequest request = new AiConfirmRequest();
        request.setConfirmToken(token);
        return request;
    }
}
