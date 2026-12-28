package com.ktv.transaction.booking.persist;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.service.impl.BookingTxService;
import com.ktv.transaction.booking.timeout.TimeoutMessagePublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 消费端幂等终审单测：新建成功、已存在状态收敛（PENDING/CANCELLED/EXPIRED/其他）、
 * create 异常后 selectById 复核（并发重复/主键冲突幂等 vs 真冲突 rethrow）。
 */
@DisplayName("BookingPersistService")
class BookingPersistServiceTest {

    private static final Long BOOKING_ID = 1001L;
    private static final Long ROOM_ID = 2002L;
    private static final Long CUSTOMER_ID = 7001L;

    private BookingMapper bookingMapper;
    private BookingTxService bookingTxService;
    private BookingGateway bookingGateway;
    private TimeoutMessagePublisher timeoutMessagePublisher;
    private ReservationStatusStore reservationStatusStore;
    private BookingPersistService service;

    @BeforeEach
    void setUp() {
        bookingMapper = mock(BookingMapper.class);
        bookingTxService = mock(BookingTxService.class);
        bookingGateway = mock(BookingGateway.class);
        timeoutMessagePublisher = mock(TimeoutMessagePublisher.class);
        reservationStatusStore = mock(ReservationStatusStore.class);
        service = new BookingPersistService(bookingMapper, bookingTxService, bookingGateway,
                timeoutMessagePublisher, reservationStatusStore);
    }

    private static PersistMessage message() {
        return new PersistMessage(
                BOOKING_ID,
                "BK202612190001",
                CUSTOMER_ID,
                1111L,
                "KTV测试店",
                ROOM_ID,
                "A包厢",
                3333L,
                "大包",
                4444L,
                "欢唱套餐",
                12800L,
                120,
                LocalDateTime.of(2026, 12, 20, 20, 0, 0),
                LocalDateTime.of(2026, 12, 20, 22, 0, 0),
                "PENDING_PAYMENT",
                LocalDateTime.of(2026, 12, 19, 20, 15, 30));
    }

    private static BookingDO existing(String status) {
        BookingDO booking = message().toBookingDO();
        booking.setBookingStatus(status);
        return booking;
    }

    @Test
    @DisplayName("新建成功：create → confirmAfterPersist → 补发超时消息 → remove 状态")
    void newBookingCreatesThenConfirmsAndCleansStatus() {
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(null);

        service.persist(message());

        ArgumentCaptor<BookingDO> captor = ArgumentCaptor.forClass(BookingDO.class);
        InOrder inOrder = inOrder(bookingTxService, bookingGateway, timeoutMessagePublisher, reservationStatusStore);
        inOrder.verify(bookingTxService).create(captor.capture());
        inOrder.verify(bookingGateway).confirmAfterPersist(any(BookingDO.class));
        inOrder.verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
        inOrder.verify(reservationStatusStore).remove(BOOKING_ID);

        BookingDO created = captor.getValue();
        assertEquals(BOOKING_ID, created.getId());
        assertEquals(ROOM_ID, created.getRoomId());
        assertEquals(CUSTOMER_ID, created.getCustomerId());
        assertEquals(12800L, created.getPackagePrice());
        assertEquals(message().startTime(), created.getStartTime());
        assertEquals(message().expiresAt(), created.getExpiresAt());
        verify(bookingMapper, org.mockito.Mockito.times(1)).selectById(BOOKING_ID);
    }

    @Test
    @DisplayName("已存在 PENDING_PAYMENT：不 create，幂等补 confirm + 超时消息 + remove")
    void existingPendingConvergesWithConfirmAndTimeout() {
        BookingDO existing = existing("PENDING_PAYMENT");
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(existing);

        service.persist(message());

        verifyNoInteractions(bookingTxService);
        verify(bookingGateway).confirmAfterPersist(existing);
        verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
        verify(reservationStatusStore).remove(BOOKING_ID);
    }

    @Test
    @DisplayName("已存在 CANCELLED：绝不 confirmHold/不发超时消息，只 remove")
    void existingCancelledSkipsConfirm() {
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(existing("CANCELLED"));

        service.persist(message());

        verifyNoInteractions(bookingTxService, bookingGateway, timeoutMessagePublisher);
        verify(reservationStatusStore).remove(BOOKING_ID);
    }

    @Test
    @DisplayName("已存在 EXPIRED：绝不 confirmHold/不发超时消息，只 remove")
    void existingExpiredSkipsConfirm() {
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(existing("EXPIRED"));

        service.persist(message());

        verifyNoInteractions(bookingTxService, bookingGateway, timeoutMessagePublisher);
        verify(reservationStatusStore).remove(BOOKING_ID);
    }

    @Test
    @DisplayName("已存在 CONFIRMED/其他状态：只 remove 状态 key")
    void existingConfirmedRemovesOnly() {
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(existing("CONFIRMED"));

        service.persist(message());

        verifyNoInteractions(bookingTxService, bookingGateway, timeoutMessagePublisher);
        verify(reservationStatusStore).remove(BOOKING_ID);
    }

    @Test
    @DisplayName("create 抛 40901 且复核仍不存在：真冲突原样 rethrow，不 confirm/不 remove")
    void conflictWithNoExistingRethrows() {
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(null);
        BizException conflict = new BizException(ResultCode.BOOKING_TIME_CONFLICT);
        doThrow(conflict).when(bookingTxService).create(any());

        BizException ex = assertThrows(BizException.class, () -> service.persist(message()));

        assertSame(conflict, ex);
        verify(bookingMapper, org.mockito.Mockito.times(2)).selectById(BOOKING_ID);
        verifyNoInteractions(bookingGateway, timeoutMessagePublisher, reservationStatusStore);
    }

    @Test
    @DisplayName("并发重复：create 抛 40901 但复核存在 PENDING_PAYMENT → 幂等收敛")
    void conflictButExistingPendingConverges() {
        BookingDO after = existing("PENDING_PAYMENT");
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(null).thenReturn(after);
        doThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT)).when(bookingTxService).create(any());

        service.persist(message());

        verify(bookingMapper, org.mockito.Mockito.times(2)).selectById(BOOKING_ID);
        verify(bookingGateway).confirmAfterPersist(after);
        verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
        verify(reservationStatusStore).remove(BOOKING_ID);
    }

    @Test
    @DisplayName("DuplicateKeyException 后复核存在 → 幂等收敛（不 rethrow）")
    void duplicateKeyButExistingConverges() {
        BookingDO after = existing("PENDING_PAYMENT");
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(null).thenReturn(after);
        doThrow(new DuplicateKeyException("dup")).when(bookingTxService).create(any());

        service.persist(message());

        verify(bookingGateway).confirmAfterPersist(after);
        verify(timeoutMessagePublisher).publish(BOOKING_ID, ROOM_ID);
        verify(reservationStatusStore).remove(BOOKING_ID);
    }

    @Test
    @DisplayName("系统异常且复核不存在：原样 rethrow 交 listener 重试")
    void systemExceptionWithNoExistingRethrows() {
        when(bookingMapper.selectById(BOOKING_ID)).thenReturn(null);
        IllegalStateException boom = new IllegalStateException("db down");
        doThrow(boom).when(bookingTxService).create(any());

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> service.persist(message()));

        assertSame(boom, ex);
        verify(bookingGateway, never()).confirmAfterPersist(any());
        verify(reservationStatusStore, never()).remove(anyLong());
    }
}
