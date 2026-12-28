package com.ktv.transaction.booking.service.impl;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.service.RoomRealtimeService;
import com.ktv.transaction.booking.vo.BlockedIntervalVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;
import com.ktv.transaction.client.RoomReadClient;
import com.ktv.transaction.client.RoomTypeReadClient;
import com.ktv.transaction.client.SetMealReadClient;
import com.ktv.transaction.client.StoreReadClient;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingRoomRealtimeServiceTest {

    private static final long STORE_ID = 1001L;
    private static final long ROOM_1 = 2001L;
    private static final long ROOM_2 = 2002L;
    private static final long ROOM_3 = 2003L;

    private RoomReadClient roomReadClient;
    private StoreReadClient storeReadClient;
    private BookingMapper bookingMapper;
    private RoomRealtimeService roomRealtimeService;

    @BeforeEach
    void setUp() {
        roomReadClient = mock(RoomReadClient.class);
        storeReadClient = mock(StoreReadClient.class);
        bookingMapper = mock(BookingMapper.class);
        roomRealtimeService = new RoomRealtimeServiceImpl(storeReadClient, roomReadClient, bookingMapper);
    }

    @Test
    @DisplayName("多房分组：占用只落到对应房间，CLOSED 全店复用")
    void groupsOccupancyByRoomAndMergesClosed() {
        LocalDate date = LocalDate.now().plusDays(1);
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store(LocalTime.of(18, 0), LocalTime.MIDNIGHT));
        when(roomReadClient.requirePage(STORE_ID, 1, 1000, null, "ENABLED", null))
                .thenReturn(new PageResult<>(List.of(room(ROOM_1), room(ROOM_2)), 2, 1, 1000));
        BookingDO occupied = new BookingDO();
        occupied.setRoomId(ROOM_1);
        occupied.setStartTime(date.atTime(19, 0));
        occupied.setEndTime(date.atTime(21, 0));
        when(bookingMapper.queryOccupiedByStoreAndWindow(eq(STORE_ID), any(), any()))
                .thenReturn(List.of(occupied));

        List<RoomRealtimeVO> realtime = roomRealtimeService.listRoomRealtime(STORE_ID, date);

        assertEquals(2, realtime.size());
        RoomRealtimeVO room1 = realtime.get(0);
        RoomRealtimeVO room2 = realtime.get(1);
        assertEquals(ROOM_1, room1.getRoomId());
        assertInterval(room1.getBlockedIntervals().get(0), date.atStartOfDay(),
                date.atTime(18, 0), "CLOSED");
        assertInterval(room1.getBlockedIntervals().get(1), date.atTime(19, 0),
                date.atTime(21, 3), "OCCUPIED");
        assertEquals(1, room2.getBlockedIntervals().size());
        assertEquals("CLOSED", room2.getBlockedIntervals().get(0).getReason());
        assertEquals("FREE", room1.getCurrentStatus().getStatus());
        assertEquals("FREE", room2.getCurrentStatus().getStatus());
        assertEquals(date.atStartOfDay(), room1.getDisplayStart());
        assertEquals(date.plusDays(1).atStartOfDay(), room1.getDisplayEnd());

        verify(storeReadClient).requireById(STORE_ID);
        verify(roomReadClient).requirePage(STORE_ID, 1, 1000, null, "ENABLED", null);
        verify(bookingMapper).queryOccupiedByStoreAndWindow(eq(STORE_ID), any(), any());
    }

    @Test
    @DisplayName("跨夜营业：次日 00:00-02:00 不是 CLOSED")
    void crossMidnightBusinessHours() {
        LocalDate date = LocalDate.now().plusDays(1);
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store(LocalTime.of(18, 0), LocalTime.of(2, 0)));
        when(roomReadClient.requirePage(STORE_ID, 1, 1000, null, "ENABLED", null))
                .thenReturn(new PageResult<>(List.of(room(ROOM_1)), 1, 1, 1000));
        when(bookingMapper.queryOccupiedByStoreAndWindow(eq(STORE_ID), any(), any()))
                .thenReturn(List.of());

        List<RoomRealtimeVO> realtime = roomRealtimeService.listRoomRealtime(STORE_ID, date);

        List<BlockedIntervalVO> blocked = realtime.get(0).getBlockedIntervals();
        assertEquals(1, blocked.size());
        assertEquals(date.atTime(2, 0), blocked.get(0).getStartTime());
        assertEquals(date.atTime(18, 0), blocked.get(0).getEndTime());
        assertFalse(blocked.stream().anyMatch(i -> i.getStartTime().equals(date.atStartOfDay())));
    }

    @Test
    @DisplayName("批量房态：一次全店查询判定 FREE/BOOKED/IN_USE，不再逐房查库")
    void batchStatusUsesSingleStoreQueryAndPrefersInUse() {
        LocalDate date = LocalDate.now();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime bookedEnd = now.plusHours(1);
        LocalDateTime inUseEnd = now.plusHours(2);
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT));
        when(roomReadClient.requirePage(STORE_ID, 1, 1000, null, "ENABLED", null))
                .thenReturn(new PageResult<>(List.of(room(ROOM_1), room(ROOM_2), room(ROOM_3)), 3, 1, 1000));
        when(bookingMapper.queryOccupiedByStoreAndWindow(eq(STORE_ID), any(), any()))
                .thenReturn(List.of(
                        occupied(ROOM_2, now.minusHours(1), bookedEnd, "CONFIRMED"),
                        occupied(ROOM_3, now.minusHours(1), inUseEnd, "IN_USE")));

        List<RoomRealtimeVO> realtime = roomRealtimeService.listRoomRealtime(STORE_ID, date);

        Map<Long, RoomRealtimeVO> byRoom = realtime.stream()
                .collect(Collectors.toMap(RoomRealtimeVO::getRoomId, Function.identity()));
        assertEquals("FREE", byRoom.get(ROOM_1).getCurrentStatus().getStatus());
        assertEquals("BOOKED", byRoom.get(ROOM_2).getCurrentStatus().getStatus());
        assertEquals(bookedEnd, byRoom.get(ROOM_2).getCurrentStatus().getEndsAt());
        assertEquals("IN_USE", byRoom.get(ROOM_3).getCurrentStatus().getStatus());
        assertEquals(inUseEnd, byRoom.get(ROOM_3).getCurrentStatus().getEndsAt());
        verify(bookingMapper, times(1)).queryOccupiedByStoreAndWindow(eq(STORE_ID), any(), any());
        verify(bookingMapper, never()).queryOccupiedByRoomAndWindow(any(Long.class), any(), any());
    }

    @Test
    @DisplayName("date 早于今天：40001，且不访问远程")
    void pastDateIsRejectedBeforeRemoteCalls() {
        BizException ex = assertThrows(BizException.class,
                () -> roomRealtimeService.listRoomRealtime(STORE_ID, LocalDate.now().minusDays(1)));

        assertEquals(ResultCode.PARAM_ERROR, ex.getResultCode());
        verifyNoInteractions(storeReadClient, roomReadClient, bookingMapper);
    }

    @Test
    @DisplayName("门店不存在：40401")
    void missingStoreReturnsNotFound() {
        when(storeReadClient.requireById(STORE_ID)).thenThrow(new BizException(ResultCode.NOT_FOUND));

        BizException ex = assertThrows(BizException.class,
                () -> roomRealtimeService.listRoomRealtime(STORE_ID, LocalDate.now()));

        assertEquals(ResultCode.NOT_FOUND, ex.getResultCode());
        verifyNoInteractions(roomReadClient, bookingMapper);
    }

    @Test
    @DisplayName("营业时间缺失：50001，不吞")
    void missingBusinessHoursReturnsSystemError() {
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store(null, null));
        when(roomReadClient.requirePage(STORE_ID, 1, 1000, null, "ENABLED", null))
                .thenReturn(new PageResult<>(List.of(room(ROOM_1)), 1, 1, 1000));

        BizException ex = assertThrows(BizException.class,
                () -> roomRealtimeService.listRoomRealtime(STORE_ID, LocalDate.now()));

        assertEquals(ResultCode.SYSTEM_ERROR, ex.getResultCode());
        verifyNoInteractions(bookingMapper);
    }

    private static StoreReadDTO store(LocalTime open, LocalTime close) {
        return new StoreReadDTO(STORE_ID, "测试门店", "杭州市", "西湖区", "测试路1号", "0571-00000000",
                "OPEN", open, close);
    }

    private static RoomReadDTO room(long id) {
        return new RoomReadDTO(id, STORE_ID, 3001L, "V" + id, "ENABLED", "小包", 4, 2, 4);
    }

    private static BookingDO occupied(long roomId, LocalDateTime start, LocalDateTime end, String status) {
        BookingDO booking = new BookingDO();
        booking.setRoomId(roomId);
        booking.setStartTime(start);
        booking.setEndTime(end);
        booking.setBookingStatus(status);
        return booking;
    }

    private static void assertInterval(BlockedIntervalVO vo, LocalDateTime start,
                                       LocalDateTime end, String reason) {
        assertEquals(start, vo.getStartTime());
        assertEquals(end, vo.getEndTime());
        assertEquals(reason, vo.getReason());
    }
}
