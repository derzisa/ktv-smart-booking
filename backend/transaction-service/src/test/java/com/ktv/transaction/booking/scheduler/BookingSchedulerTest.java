package com.ktv.transaction.booking.scheduler;

import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingSchedulerTest {

    private BookingMapper bookingMapper;
    private BookingSchedulerTxService txService;
    private BookingGateway bookingGateway;
    private BookingScheduler scheduler;

    @BeforeEach
    void setUp() {
        bookingMapper = mock(BookingMapper.class);
        txService = mock(BookingSchedulerTxService.class);
        bookingGateway = mock(BookingGateway.class);
        scheduler = new BookingScheduler(bookingMapper, txService, bookingGateway);
    }

    @Test
    @DisplayName("超时关单成功才移除座位表占位，失败不调用")
    void timeoutSuccessRemovesSeat() {
        when(bookingMapper.selectTimeoutCandidates()).thenReturn(List.of(booking(1L, 100L), booking(2L, 101L)));
        when(txService.expire(1L, 100L)).thenReturn(true);
        when(txService.expire(2L, 101L)).thenReturn(false);

        scheduler.scanTimeoutBookings();

        verify(bookingGateway).onBookingExpired(100L, 1L);
        verify(bookingGateway, org.mockito.Mockito.never()).onBookingExpired(101L, 2L);
    }

    @Test
    @DisplayName("单条失败不打断同批其他记录")
    void singleFailureDoesNotStopBatch() {
        BookingDO failed = booking(1L, 100L);
        BookingDO next = booking(2L, 101L);
        when(bookingMapper.selectStartCandidates()).thenReturn(List.of(failed, next));
        when(txService.openDoor(1L, 100L)).thenThrow(new IllegalStateException("boom"));
        when(txService.openDoor(2L, 101L)).thenReturn(true);

        assertDoesNotThrow(scheduler::scanStartBookings);

        verify(txService).openDoor(2L, 101L);
    }

    @Test
    @DisplayName("三类扫描分别调用对应事务方法")
    void eachScanCallsMatchingTransactionMethod() {
        when(bookingMapper.selectTimeoutCandidates()).thenReturn(List.of(booking(1L, 100L)));
        when(bookingMapper.selectStartCandidates()).thenReturn(List.of(booking(2L, 101L)));
        when(bookingMapper.selectEndCandidates()).thenReturn(List.of(booking(3L, 102L)));
        when(txService.expire(1L, 100L)).thenReturn(true);
        when(txService.openDoor(2L, 101L)).thenReturn(true);
        when(txService.complete(3L)).thenReturn(true);

        scheduler.scanTimeoutBookings();
        scheduler.scanStartBookings();
        scheduler.scanEndBookings();

        verify(txService).expire(1L, 100L);
        verify(txService).openDoor(2L, 101L);
        verify(txService).complete(3L);
    }

    private static BookingDO booking(long id, long roomId) {
        BookingDO booking = new BookingDO();
        booking.setId(id);
        booking.setRoomId(roomId);
        return booking;
    }
}
