package com.ktv.transaction.booking.scheduler;

import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.mapper.RoomBookingGuardMapper;
import com.ktv.transaction.device.mapper.DeviceEventMapper;
import com.ktv.transaction.order.mapper.OrderMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingSchedulerTxServiceTest {

    private BookingMapper bookingMapper;
    private RoomBookingGuardMapper guardMapper;
    private DeviceEventMapper deviceEventMapper;
    private OrderMapper orderMapper;
    private BookingSchedulerTxService txService;

    @BeforeEach
    void setUp() {
        bookingMapper = mock(BookingMapper.class);
        guardMapper = mock(RoomBookingGuardMapper.class);
        deviceEventMapper = mock(DeviceEventMapper.class);
        orderMapper = mock(OrderMapper.class);
        txService = new BookingSchedulerTxService(bookingMapper, guardMapper, deviceEventMapper, orderMapper);
    }

    @Test
    @DisplayName("超时关单：guard 不存在/条件更新 0 行都跳过")
    void expireSkipsWhenGuardMissingOrUpdateZero() {
        when(guardMapper.lockByRoomId(100L)).thenReturn(null);
        assertFalse(txService.expire(1L, 100L));
        verifyNoInteractions(bookingMapper, deviceEventMapper);

        when(guardMapper.lockByRoomId(101L)).thenReturn(101L);
        when(bookingMapper.expirePending(2L)).thenReturn(0);
        assertFalse(txService.expire(2L, 101L));
        verify(orderMapper, never()).closePendingOrderByBookingId(2L);
    }

    @Test
    @DisplayName("超时关单：booking 更新后关闭订单")
    void expireClosesOrderAfterBookingUpdated() {
        when(guardMapper.lockByRoomId(100L)).thenReturn(100L);
        when(bookingMapper.expirePending(1L)).thenReturn(1);

        assertTrue(txService.expire(1L, 100L));

        verify(orderMapper).closePendingOrderByBookingId(1L);
    }

    @Test
    @DisplayName("到点开门：条件更新 0 行不插事件")
    void openDoorSkipsWhenBookingNotUpdated() {
        when(bookingMapper.startConfirmed(1L)).thenReturn(0);

        assertFalse(txService.openDoor(1L, 100L));

        verifyNoInteractions(deviceEventMapper);
    }

    @Test
    @DisplayName("到点开门：更新成功写一条 OPEN_DOOR 事件")
    void openDoorInsertsEventWithIdempotencyKey() {
        when(bookingMapper.startConfirmed(1L)).thenReturn(1);
        when(deviceEventMapper.insertOpenDoorEvent(anyLong(), eq(1L), eq(100L), eq("OPEN_DOOR:1")))
                .thenReturn(1);

        assertTrue(txService.openDoor(1L, 100L));

        verify(deviceEventMapper).insertOpenDoorEvent(anyLong(), eq(1L), eq(100L), eq("OPEN_DOOR:1"));
    }

    @Test
    @DisplayName("到点开门：唯一键冲突吞掉并视为成功")
    void openDoorSwallowsDuplicateKey() {
        when(bookingMapper.startConfirmed(1L)).thenReturn(1);
        doThrow(new DuplicateKeyException("duplicate"))
                .when(deviceEventMapper)
                .insertOpenDoorEvent(anyLong(), eq(1L), eq(100L), eq("OPEN_DOOR:1"));

        assertDoesNotThrow(() -> assertTrue(txService.openDoor(1L, 100L)));
    }

    @Test
    @DisplayName("到点完成：条件更新 1 行成功、0 行跳过")
    void completeOnlyWhenInUseStillMatches() {
        when(bookingMapper.completeInUse(1L)).thenReturn(1);
        when(bookingMapper.completeInUse(2L)).thenReturn(0);

        assertTrue(txService.complete(1L));
        assertFalse(txService.complete(2L));
    }
}
