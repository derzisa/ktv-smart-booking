package com.ktv.transaction.booking.gateway;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.lock.LockMode;
import com.ktv.transaction.booking.lock.LockStrategy;
import com.ktv.transaction.booking.persist.BookingPersistPublisher;
import com.ktv.transaction.booking.persist.PersistPublishResult;
import com.ktv.transaction.booking.persist.ReservationStatusStore;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.booking.seat.SeatJudgeMode;
import com.ktv.transaction.booking.seat.SeatStrategy;
import com.ktv.transaction.booking.service.impl.BookingTxService;
import com.ktv.transaction.booking.timeout.TimeoutMessagePublisher;
import com.ktv.transaction.order.entity.OrderDO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * BookingGateway 接线测试：验证
 * seatStrategy.executeCreate(booking, () -> lockStrategy.execute(roomId, () -> bookingTxService.create(booking)))
 * 的调用顺序、超时消息发布、V4 async 分流与失败回落、以及耗时日志。
 */
@DisplayName("BookingGateway 接线与 async 分流")
class BookingGatewayTest {

    private static final long ROOM_ID = 2001L;
    private static final long BOOKING_ID = 1001L;
    private static final long CUSTOMER_ID = 7001L;

    private SeatStrategy seatStrategy;
    private LockStrategy lockStrategy;
    private BookingTxService bookingTxService;
    private BookingPersistPublisher bookingPersistPublisher;
    private ReservationStatusStore reservationStatusStore;
    private TimeoutMessagePublisher timeoutMessagePublisher;
    private BookingGateway gateway;

    @BeforeEach
    void setUp() {
        seatStrategy = mock(SeatStrategy.class);
        lockStrategy = mock(LockStrategy.class);
        bookingTxService = mock(BookingTxService.class);
        bookingPersistPublisher = mock(BookingPersistPublisher.class);
        reservationStatusStore = mock(ReservationStatusStore.class);
        timeoutMessagePublisher = mock(TimeoutMessagePublisher.class);
        gateway = gatewayOf("sync", false);

        when(seatStrategy.getMode()).thenReturn(SeatJudgeMode.LUA);
        when(seatStrategy.executeCreate(any(), any())).thenAnswer(invocation -> {
            Supplier<?> next = invocation.getArgument(1);
            return next.get();
        });
        when(lockStrategy.execute(any(), any())).thenAnswer(invocation -> {
            Supplier<?> action = invocation.getArgument(1);
            return action.get();
        });
    }

    private BookingGateway gatewayOf(String rawPersistMode, boolean persistMqEnabled) {
        return new BookingGateway(seatStrategy, lockStrategy, LockMode.GUARD, bookingTxService,
                bookingPersistPublisher, reservationStatusStore, timeoutMessagePublisher,
                rawPersistMode, persistMqEnabled);
    }

    private static BookingDO booking() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(20).withMinute(0).withSecond(0).withNano(0);
        return BookingDO.builder()
                .id(BOOKING_ID)
                .bookingNo("BK1001")
                .customerId(CUSTOMER_ID)
                .storeId(1001L)
                .storeName("测试门店")
                .roomId(ROOM_ID)
                .roomName("V01")
                .roomTypeId(3001L)
                .roomTypeName("小包")
                .setMealId(4001L)
                .setMealName("测试套餐")
                .packagePrice(12800L)
                .durationMinutes(120)
                .startTime(start)
                .endTime(start.plusMinutes(120))
                .bookingStatus("PENDING_PAYMENT")
                .expiresAt(LocalDateTime.now().plusMinutes(15))
                .build();
    }

    private static OrderDO orderOf(long orderId) {
        OrderDO order = new OrderDO();
        order.setId(orderId);
        order.setOrderNo("ORD" + orderId);
        order.setPaymentStatus("PENDING_PAYMENT");
        order.setPayableAmount(12800L);
        return order;
    }

    private static ListAppender<ILoggingEvent> attachLog() {
        Logger logger = (Logger) LoggerFactory.getLogger(BookingGateway.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    // ==================== 同步接线 ====================

    @Test
    @DisplayName("接线：executeCreate 的 next 走 lockStrategy.execute → bookingTxService.create，返回订单并发布延迟消息")
    void wiresSeatToLockToTx() {
        BookingDO booking = booking();
        OrderDO order = orderOf(88L);
        when(bookingTxService.create(booking)).thenReturn(order);
        ListAppender<ILoggingEvent> appender = attachLog();

        BookingCreateResult result = gateway.create(booking);

        assertNotNull(result.booking());
        assertNull(result.reservationId());
        assertEquals(88L, result.booking().getOrderId());
        assertEquals("ORD88", result.booking().getOrderNo());
        assertEquals("PENDING_PAYMENT", result.booking().getBookingStatus());
        assertEquals(12800L, result.booking().getPayableAmount());
        verify(seatStrategy).executeCreate(eq(booking), any());
        verify(lockStrategy).execute(eq(ROOM_ID), any());
        verify(bookingTxService).create(booking);
        verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
        assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains("lockMode=guard")
                && e.getFormattedMessage().contains("seatMode=lua")
                && e.getFormattedMessage().contains("success=true")));
    }

    @Test
    @DisplayName("超时消息发布失败：仍返回订单，仅记 ERROR，不影响 success=true 日志")
    void publishFailureStillReturnsOrder() {
        BookingDO booking = booking();
        OrderDO order = orderOf(88L);
        when(bookingTxService.create(booking)).thenReturn(order);
        doThrow(new IllegalStateException("mq down")).when(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
        ListAppender<ILoggingEvent> appender = attachLog();

        BookingCreateResult result = gateway.create(booking);

        assertNotNull(result.booking());
        verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
        assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains("超时关单MQ消息发布失败")));
        assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains("success=true")));
    }

    @Test
    @DisplayName("DB 冲突异常：原样抛出，不发布超时消息，耗时日志 success=false")
    void propagatesConflictAndLogsFailure() {
        BookingDO booking = booking();
        when(bookingTxService.create(booking)).thenThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT));
        ListAppender<ILoggingEvent> appender = attachLog();

        BizException ex = assertThrows(BizException.class, () -> gateway.create(booking));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        verifyNoInteractions(timeoutMessagePublisher);
        assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains("success=false")));
    }

    @Test
    @DisplayName("锁冲突：40901 原样抛出，不进入 DB，不发超时消息，耗时日志 success=false")
    void propagatesLockConflictWithoutDb() {
        BookingDO booking = booking();
        doThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT))
                .when(lockStrategy).execute(eq(ROOM_ID), any());
        ListAppender<ILoggingEvent> appender = attachLog();

        BizException ex = assertThrows(BizException.class, () -> gateway.create(booking));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        verifyNoInteractions(bookingTxService, timeoutMessagePublisher);
        assertTrue(appender.list.stream().anyMatch(e -> e.getFormattedMessage().contains("success=false")));
    }

    // ==================== V4 async 分流 ====================

    @Test
    @DisplayName("async + mq.enabled=false：不走异步，直接 sync 返回 200")
    void asyncModeButMqDisabledFallsBackToSync() {
        BookingDO booking = booking();
        when(bookingTxService.create(booking)).thenReturn(orderOf(88L));

        BookingCreateResult result = gatewayOf("async", false).create(booking);

        assertNull(result.reservationId());
        assertNotNull(result.booking());
        verify(seatStrategy, never()).holdForAsync(any());
        verifyNoInteractions(bookingPersistPublisher, reservationStatusStore);
        verify(seatStrategy).executeCreate(eq(booking), any());
        verify(lockStrategy).execute(eq(ROOM_ID), any());
        verify(bookingTxService).create(booking);
        verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
    }

    @Test
    @DisplayName("async + holdForAsync 返回 null：回落 sync，不写 PENDING 不发消息")
    void asyncHoldNullFallsBackToSync() {
        BookingDO booking = booking();
        when(seatStrategy.holdForAsync(booking)).thenReturn(null);
        when(bookingTxService.create(booking)).thenReturn(orderOf(88L));

        BookingCreateResult result = gatewayOf("async", true).create(booking);

        assertNull(result.reservationId());
        assertNotNull(result.booking());
        verify(seatStrategy).holdForAsync(booking);
        verifyNoInteractions(bookingPersistPublisher, reservationStatusStore);
        verify(seatStrategy).executeCreate(eq(booking), any());
        verify(lockStrategy).execute(eq(ROOM_ID), any());
        verify(bookingTxService).create(booking);
    }

    @Test
    @DisplayName("async holdForAsync 抛 40901：原样抛出，不落库不发消息")
    void asyncHoldConflictPropagates() {
        BookingDO booking = booking();
        when(seatStrategy.holdForAsync(booking)).thenThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT));

        BizException ex = assertThrows(BizException.class,
                () -> gatewayOf("async", true).create(booking));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        verifyNoInteractions(bookingPersistPublisher, reservationStatusStore, bookingTxService,
                timeoutMessagePublisher);
        verify(seatStrategy, never()).executeCreate(any(), any());
    }

    @Test
    @DisplayName("async ACKED：markPending 后发消息，返回 202 reservationId=bookingId，不调 sync")
    void asyncAckedReturnsAccepted() {
        BookingDO booking = booking();
        when(seatStrategy.holdForAsync(booking)).thenReturn("hold");
        when(bookingPersistPublisher.publishAndAwait(any())).thenReturn(PersistPublishResult.ACKED);

        BookingCreateResult result = gatewayOf("async", true).create(booking);

        ArgumentCaptor<PersistMessage> captor = ArgumentCaptor.forClass(PersistMessage.class);
        verify(bookingPersistPublisher).publishAndAwait(captor.capture());
        PersistMessage published = captor.getValue();
        assertNull(result.booking());
        assertEquals(String.valueOf(published.id()), result.reservationId());
        assertEquals(CUSTOMER_ID, published.customerId());
        verify(reservationStatusStore).markPending(published.id(), CUSTOMER_ID);
        verify(reservationStatusStore, never()).remove(anyLong());
        verify(seatStrategy, never()).releaseAfterFailure(any());
        verify(seatStrategy, never()).executeCreate(any(), any());
        verifyNoInteractions(bookingTxService, timeoutMessagePublisher);
    }

    @Test
    @DisplayName("async UNKNOWN（confirm 超时）：不回退不释放 hold，返回 202 reservationId")
    void asyncUnknownReturnsAcceptedWithoutRelease() {
        BookingDO booking = booking();
        when(seatStrategy.holdForAsync(booking)).thenReturn("hold");
        when(bookingPersistPublisher.publishAndAwait(any())).thenReturn(PersistPublishResult.UNKNOWN);

        BookingCreateResult result = gatewayOf("async", true).create(booking);

        assertNotNull(result.reservationId());
        assertNull(result.booking());
        verify(reservationStatusStore).markPending(Long.valueOf(result.reservationId()), CUSTOMER_ID);
        verify(seatStrategy, never()).releaseAfterFailure(any());
        verify(reservationStatusStore, never()).remove(anyLong());
        verify(seatStrategy, never()).executeCreate(any(), any());
        verifyNoInteractions(bookingTxService, timeoutMessagePublisher);
    }

    @Test
    @DisplayName("async FAILED：先 releaseAfterFailure + remove，再回落 sync 返回 200，无自撞")
    void asyncFailedReleasesThenFallsBackToSync() {
        BookingDO booking = booking();
        when(seatStrategy.holdForAsync(booking)).thenReturn("hold");
        when(bookingPersistPublisher.publishAndAwait(any())).thenReturn(PersistPublishResult.FAILED);
        when(bookingTxService.create(booking)).thenReturn(orderOf(88L));

        BookingCreateResult result = gatewayOf("async", true).create(booking);

        assertNull(result.reservationId());
        assertNotNull(result.booking());
        ArgumentCaptor<PersistMessage> captor = ArgumentCaptor.forClass(PersistMessage.class);
        verify(bookingPersistPublisher).publishAndAwait(captor.capture());
        Long bookingId = captor.getValue().id();
        InOrder inOrder = inOrder(seatStrategy, reservationStatusStore, bookingTxService);
        inOrder.verify(seatStrategy).releaseAfterFailure(booking);
        inOrder.verify(reservationStatusStore).remove(bookingId);
        inOrder.verify(bookingTxService).create(booking);
        verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
    }

    @Test
    @DisplayName("async FAILED 后回落 sync 仍失败：异常原样抛出（hold 已释放）")
    void asyncFailedFallbackSyncAlsoFails() {
        BookingDO booking = booking();
        when(seatStrategy.holdForAsync(booking)).thenReturn("hold");
        when(bookingPersistPublisher.publishAndAwait(any())).thenReturn(PersistPublishResult.FAILED);
        when(bookingTxService.create(booking)).thenThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT));

        BizException ex = assertThrows(BizException.class,
                () -> gatewayOf("async", true).create(booking));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        verify(seatStrategy).releaseAfterFailure(booking);
        verify(reservationStatusStore).remove(BOOKING_ID);
    }
}
