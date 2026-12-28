package com.ktv.transaction.booking.service.impl;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.persist.ReservationStatusStore;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.record.ReservationStatus;
import com.ktv.transaction.booking.service.RoomRealtimeService;
import com.ktv.transaction.booking.vo.BlockedIntervalVO;
import com.ktv.transaction.booking.vo.BookingCreationStatusVO;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.booking.vo.BookingStatusCountVO;
import com.ktv.transaction.booking.vo.BookingVO;
import com.ktv.transaction.booking.vo.OccupiedIntervalVO;
import com.ktv.transaction.booking.vo.RoomRealtimeDetailVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;
import com.ktv.transaction.client.RoomReadClient;
import com.ktv.transaction.client.RoomTypeReadClient;
import com.ktv.transaction.client.SetMealReadClient;
import com.ktv.transaction.client.StoreReadClient;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.RoomTypeReadDTO;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BookingServiceImplTest {

    private static final long STORE_ID = 1001L;
    private static final long ROOM_ID = 2001L;
    private static final long ROOM_TYPE_ID = 3001L;
    private static final long SET_MEAL_ID = 4001L;

    private SetMealReadClient setMealReadClient;
    private RoomReadClient roomReadClient;
    private RoomTypeReadClient roomTypeReadClient;
    private StoreReadClient storeReadClient;
    private BookingGateway bookingGateway;
    private ReservationStatusStore reservationStatusStore;
    private OrderService orderService;
    private BookingMapper bookingMapper;
    private BookingServiceImpl bookingService;
    private RoomRealtimeService roomRealtimeService;

    @BeforeEach
    void setUp() {
        setMealReadClient = mock(SetMealReadClient.class);
        roomReadClient = mock(RoomReadClient.class);
        roomTypeReadClient = mock(RoomTypeReadClient.class);
        storeReadClient = mock(StoreReadClient.class);
        bookingGateway = mock(BookingGateway.class);
        reservationStatusStore = mock(ReservationStatusStore.class);
        orderService = mock(OrderService.class);
        bookingMapper = mock(BookingMapper.class);
        bookingService = new BookingServiceImpl(bookingMapper, bookingGateway, setMealReadClient, roomReadClient,
                storeReadClient, roomTypeReadClient, orderService, reservationStatusStore);
        roomRealtimeService = new RoomRealtimeServiceImpl(storeReadClient, roomReadClient, bookingMapper);
    }

    @Test
    @DisplayName("未来无占用：营业段外为 CLOSED，推荐最早营业开始")
    void futureDayWithoutBookingsReturnsClosedOutsideBusinessHours() {
        LocalDate date = LocalDate.now().plusDays(1);
        stubRoom("ENABLED");
        stubStore(LocalTime.of(18, 0), LocalTime.of(2, 0));
        stubOccupancy(List.of(), List.of());

        RoomRealtimeDetailVO vo = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 60);

        assertEquals(date.atStartOfDay(), vo.getDisplayStart());
        assertEquals(date.plusDays(1).atStartOfDay(), vo.getDisplayEnd());
        assertEquals(1, vo.getBlockedIntervals().size());
        BlockedIntervalVO closed = vo.getBlockedIntervals().get(0);
        assertEquals(date.atTime(2, 0), closed.getStartTime());
        assertEquals(date.atTime(18, 0), closed.getEndTime());
        assertEquals("CLOSED", closed.getReason());
        assertEquals(date.atStartOfDay(), vo.getSuggestedStartTime());
        assertEquals("FREE", vo.getCurrentStatus().getStatus());
        assertNull(vo.getCurrentStatus().getEndsAt());
    }

    @Test
    @DisplayName("跨夜营业：次日 00:00-02:00 不算 CLOSED")
    void crossMidnightOpenSegmentIsNotClosed() {
        LocalDate date = LocalDate.now().plusDays(1);
        stubRoom("ENABLED");
        stubStore(LocalTime.of(18, 0), LocalTime.of(2, 0));
        stubOccupancy(List.of(), List.of());

        RoomRealtimeDetailVO vo = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 30);

        assertTrue(vo.getBlockedIntervals().stream()
                .noneMatch(i -> i.getStartTime().equals(date.atStartOfDay())));
    }

    @Test
    @DisplayName("预约结束后的 3 分钟打扫期：推荐起点跳过")
    void suggestedStartSkipsCleaningBuffer() {
        LocalDate date = LocalDate.now().plusDays(1);
        LocalDateTime bookingStart = date.atTime(19, 0);
        LocalDateTime bookingEnd = date.atTime(21, 0);
        stubRoom("ENABLED");
        stubStore(LocalTime.of(18, 30), LocalTime.of(23, 59));
        stubOccupancy(
                List.of(occupied(bookingStart, bookingEnd, "CONFIRMED")),
                List.of());

        RoomRealtimeDetailVO vo = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 60);

        assertEquals(date.atTime(21, 3), vo.getSuggestedStartTime());
        assertEquals(date.atTime(21, 3), vo.getBlockedIntervals().get(1).getEndTime());
    }

    @Test
    @DisplayName("23:30 + 120 分钟：开始不超 23:59，结束跨到次日 01:30")
    void lateStartCanCrossMidnight() {
        LocalDate date = LocalDate.now().plusDays(1);
        stubRoom("ENABLED");
        stubStore(LocalTime.of(8, 0), LocalTime.of(4, 0));
        stubOccupancy(
                List.of(occupied(date.atStartOfDay(), date.atTime(23, 27), "CONFIRMED")),
                List.of());

        RoomRealtimeDetailVO vo = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 120);

        assertEquals(date.atTime(23, 30), vo.getSuggestedStartTime());
        assertEquals(date.plusDays(1).atTime(1, 30),
                vo.getSuggestedStartTime().plusMinutes(120));
        assertTrue(vo.getBlockedIntervals().stream()
                .allMatch(interval -> !interval.getEndTime().isAfter(vo.getDisplayEnd())));
    }

    @Test
    @DisplayName("扩展窗口后仍不推荐 23:59 之后的开始时间")
    void doesNotSuggestNextDayStart() {
        LocalDate date = LocalDate.now().plusDays(1);
        stubRoom("ENABLED");
        stubStore(LocalTime.MIDNIGHT, LocalTime.of(1, 0));
        stubOccupancy(
                List.of(occupied(date.atStartOfDay(), date.atTime(1, 0), "CONFIRMED")),
                List.of());

        RoomRealtimeDetailVO vo = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 30);

        assertNull(vo.getSuggestedStartTime());
    }

    @Test
    @DisplayName("全天被占：推荐起点为 null")
    void fullyOccupiedDayHasNoSuggestion() {
        LocalDate date = LocalDate.now().plusDays(1);
        stubRoom("ENABLED");
        stubStore(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        stubOccupancy(
                List.of(occupied(date.atStartOfDay(), date.plusDays(1).atStartOfDay(), "CONFIRMED")),
                List.of());

        RoomRealtimeDetailVO vo = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 60);

        assertEquals(1, vo.getBlockedIntervals().size());
        assertEquals("OCCUPIED", vo.getBlockedIntervals().get(0).getReason());
        assertNull(vo.getSuggestedStartTime());
    }

    @Test
    @DisplayName("闭店时段不推荐：09:00 开门则推荐 09:00")
    void closedHoursAreNotSuggested() {
        LocalDate date = LocalDate.now().plusDays(1);
        stubRoom("ENABLED");
        stubStore(LocalTime.of(9, 0), LocalTime.of(17, 0));
        stubOccupancy(List.of(), List.of());

        RoomRealtimeDetailVO vo = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 60);

        assertEquals(date.atTime(9, 0), vo.getSuggestedStartTime());
        assertEquals(List.of("CLOSED", "CLOSED"),
                vo.getBlockedIntervals().stream().map(BlockedIntervalVO::getReason).toList());
    }

    @Test
    @DisplayName("今天 displayStart 为当前半小时整点，未来为 00:00")
    void todayAndFutureDisplayStartDiffer() {
        stubRoom("ENABLED");
        stubStore(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        stubOccupancy(List.of(), List.of());

        RoomRealtimeDetailVO today = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, LocalDate.now(), 60);
        LocalDate futureDate = LocalDate.now().plusDays(1);
        RoomRealtimeDetailVO future = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, futureDate, 60);

        assertEquals(0, today.getDisplayStart().getMinute() % 30);
        assertEquals(0, today.getDisplayStart().getSecond());
        assertEquals(today.getDisplayStart().plusHours(24), today.getDisplayEnd());
        assertEquals(futureDate.atStartOfDay(), future.getDisplayStart());
        assertEquals(futureDate.plusDays(1).atStartOfDay(), future.getDisplayEnd());
    }

    @Test
    @DisplayName("日期早于今天或时长非正：40001")
    void invalidDateOrDurationReturnsParamError() {
        BizException past = assertThrows(BizException.class,
                () -> roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, LocalDate.now().minusDays(1), 60));
        BizException duration = assertThrows(BizException.class,
                () -> roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, LocalDate.now(), 0));

        assertEquals(ResultCode.PARAM_ERROR, past.getResultCode());
        assertEquals(ResultCode.PARAM_ERROR, duration.getResultCode());
        verifyNoInteractions(roomReadClient, storeReadClient, bookingMapper);
    }

    @Test
    @DisplayName("房间非 ENABLED：40902")
    void disabledRoomReturnsStatusNotAllowed() {
        stubRoom("DISABLED");

        BizException ex = assertThrows(BizException.class,
                () -> roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, LocalDate.now(), 60));

        assertEquals(ResultCode.STATUS_NOT_ALLOWED, ex.getResultCode());
        verifyNoInteractions(storeReadClient, bookingMapper);
    }

    @Test
    @DisplayName("Feign 404：包厢不存在映射为 40401")
    void missingRoomMapsToNotFound() {
        when(roomReadClient.requireById(ROOM_ID)).thenThrow(new BizException(ResultCode.NOT_FOUND));

        BizException ex = assertThrows(BizException.class,
                () -> roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, LocalDate.now(), 60));

        assertEquals(ResultCode.NOT_FOUND, ex.getResultCode());
        verifyNoInteractions(storeReadClient, bookingMapper);
    }

    @Test
    @DisplayName("Feign 404：门店不存在映射为 40401")
    void missingStoreMapsToNotFound() {
        stubRoom("ENABLED");
        when(storeReadClient.requireById(STORE_ID)).thenThrow(new BizException(ResultCode.NOT_FOUND));

        BizException ex = assertThrows(BizException.class,
                () -> roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, LocalDate.now(), 60));

        assertEquals(ResultCode.NOT_FOUND, ex.getResultCode());
        verifyNoInteractions(bookingMapper);
    }

    @Test
    @DisplayName("房态：批量占用判定 FREE / BOOKED / IN_USE，结束时间取同状态最晚")
    void roomRealtimeBatchStatusMapsCurrentOccupancy() {
        long freeRoomId = 2002L;
        long bookedRoomId = 2003L;
        long inUseRoomId = 2004L;
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime endsAt = now.plusHours(1);
        List<RoomReadDTO> rooms = List.of(
                room(freeRoomId, "ENABLED"),
                room(bookedRoomId, "ENABLED"),
                room(inUseRoomId, "ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT));
        when(roomReadClient.requirePage(STORE_ID, 1, 1000, null, "ENABLED", null))
                .thenReturn(new PageResult<>(rooms, rooms.size(), 1, 1000));
        when(bookingMapper.queryOccupiedByStoreAndWindow(eq(STORE_ID), any(), any()))
                .thenReturn(List.of(
                        occupiedDo(bookedRoomId, now.minusHours(1), endsAt, "CONFIRMED"),
                        occupiedDo(inUseRoomId, now.minusHours(1), endsAt, "IN_USE")));

        List<RoomRealtimeVO> realtime = roomRealtimeService.listRoomRealtime(STORE_ID, LocalDate.now());

        Map<Long, RoomRealtimeVO> byRoom = realtime.stream()
                .collect(Collectors.toMap(RoomRealtimeVO::getRoomId, Function.identity()));
        assertEquals(3, byRoom.size());
        assertEquals("FREE", byRoom.get(freeRoomId).getCurrentStatus().getStatus());
        assertNull(byRoom.get(freeRoomId).getCurrentStatus().getEndsAt());
        assertEquals("BOOKED", byRoom.get(bookedRoomId).getCurrentStatus().getStatus());
        assertEquals(endsAt, byRoom.get(bookedRoomId).getCurrentStatus().getEndsAt());
        assertEquals("IN_USE", byRoom.get(inUseRoomId).getCurrentStatus().getStatus());
        assertEquals(endsAt, byRoom.get(inUseRoomId).getCurrentStatus().getEndsAt());
    }

    @Test
    @DisplayName("我的预约：按 customerId、分页偏移和状态查询")
    void pageMyBookingsUsesCustomerScopeAndPagination() {
        BookingVO booking = new BookingVO();
        booking.setBookingId(1L);
        booking.setCustomerId(7001L);
        when(bookingMapper.countBookingPage(7001L, null, "CONFIRMED", null)).thenReturn(12L);
        when(bookingMapper.selectBookingPage(7001L, null, "CONFIRMED", null, 10L, 10))
                .thenReturn(List.of(booking));

        PageResult<BookingVO> result = bookingService.pageMyBookings(7001L, 2, 10, "CONFIRMED");

        assertEquals(12L, result.getTotal());
        assertEquals(2, result.getPage());
        assertEquals(10, result.getSize());
        assertEquals(1, result.getRecords().size());
        verify(bookingMapper).selectBookingPage(7001L, null, "CONFIRMED", null, 10L, 10);
    }

    @Test
    @DisplayName("我的预约：分页边界非法返回 40001")
    void pageMyBookingsRejectsInvalidPaging() {
        BizException pageEx = assertThrows(BizException.class,
                () -> bookingService.pageMyBookings(7001L, 0, 10, null));
        BizException sizeEx = assertThrows(BizException.class,
                () -> bookingService.pageMyBookings(7001L, 1, 101, null));

        assertEquals(ResultCode.PARAM_ERROR, pageEx.getResultCode());
        assertEquals(ResultCode.PARAM_ERROR, sizeEx.getResultCode());
        verifyNoInteractions(bookingMapper);
    }

    @Test
    @DisplayName("我的预约详情：不存在 40401，非本人 40302")
    void getMyBookingChecksExistenceAndOwnership() {
        when(bookingMapper.selectBookingDetail(9L)).thenReturn(null);
        BookingVO other = new BookingVO();
        other.setBookingId(10L);
        other.setCustomerId(7002L);
        when(bookingMapper.selectBookingDetail(10L)).thenReturn(other);

        BizException missing = assertThrows(BizException.class,
                () -> bookingService.getMyBooking(7001L, 9L));
        BizException denied = assertThrows(BizException.class,
                () -> bookingService.getMyBooking(7001L, 10L));

        assertEquals(ResultCode.NOT_FOUND, missing.getResultCode());
        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());
    }

    @Test
    @DisplayName("管理端 role=2：强制本店；传别店 40302")
    void manageBookingStoreScope() {
        UserContext.LoginUser storeStaff = new UserContext.LoginUser(1L, "STAFF", 2, STORE_ID);
        when(bookingMapper.countBookingPage(null, STORE_ID, null, null)).thenReturn(0L);
        when(bookingMapper.selectBookingPage(null, STORE_ID, null, null, 0L, 10))
                .thenReturn(List.of());

        PageResult<BookingVO> result = bookingService.pageManageBookings(
                storeStaff, 1, 10, null, null, null);

        assertEquals(0L, result.getTotal());
        BizException denied = assertThrows(BizException.class,
                () -> bookingService.pageManageBookings(storeStaff, 1, 10, 2002L, null, null));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());
    }

    @Test
    @DisplayName("管理端 role=1：可按请求门店筛选；顾客 token 40301")
    void manageBookingHeadquarterAndCustomerScope() {
        UserContext.LoginUser headquarter = new UserContext.LoginUser(2L, "STAFF", 1, null);
        UserContext.LoginUser customer = new UserContext.LoginUser(3L, "CUSTOMER", null, null);
        LocalDate date = LocalDate.now();
        when(bookingMapper.countBookingPage(null, STORE_ID, "CONFIRMED", date)).thenReturn(1L);
        when(bookingMapper.selectBookingPage(null, STORE_ID, "CONFIRMED", date, 0L, 10))
                .thenReturn(List.of(new BookingVO()));

        PageResult<BookingVO> result = bookingService.pageManageBookings(
                headquarter, 1, 10, STORE_ID, "CONFIRMED", date);

        assertEquals(1L, result.getTotal());
        BizException denied = assertThrows(BizException.class,
                () -> bookingService.pageManageBookings(customer, 1, 10, null, null, null));
        assertEquals(ResultCode.FORBIDDEN, denied.getResultCode());
    }

    @Test
    @DisplayName("状态统计：只按当前 customerId 查询并原样返回六字段")
    void statusCountsUseCurrentCustomer() {
        BookingStatusCountVO counts = new BookingStatusCountVO();
        counts.setPendingPayment(1L);
        counts.setConfirmed(2L);
        counts.setInUse(3L);
        counts.setCompleted(4L);
        counts.setCancelled(5L);
        counts.setExpired(6L);
        when(bookingMapper.countByCustomerStatus(7001L)).thenReturn(counts);

        BookingStatusCountVO result = bookingService.getStatusCounts(7001L);

        assertEquals(1L, result.getPendingPayment());
        assertEquals(2L, result.getConfirmed());
        assertEquals(3L, result.getInUse());
        assertEquals(4L, result.getCompleted());
        assertEquals(5L, result.getCancelled());
        assertEquals(6L, result.getExpired());
        verify(bookingMapper).countByCustomerStatus(7001L);
    }

    @Test
    @DisplayName("状态统计：无记录返回全 0")
    void statusCountsEmptyAreZeros() {
        when(bookingMapper.countByCustomerStatus(7001L)).thenReturn(new BookingStatusCountVO());

        BookingStatusCountVO result = bookingService.getStatusCounts(7001L);

        assertEquals(0L, result.getPendingPayment());
        assertEquals(0L, result.getConfirmed());
        assertEquals(0L, result.getInUse());
        assertEquals(0L, result.getCompleted());
        assertEquals(0L, result.getCancelled());
        assertEquals(0L, result.getExpired());
    }

    @Test
    @DisplayName("状态统计：customerId 为空 40101")
    void statusCountsRejectAnonymous() {
        BizException ex = assertThrows(BizException.class,
                () -> bookingService.getStatusCounts(null));

        assertEquals(ResultCode.UNAUTHORIZED, ex.getResultCode());
        verifyNoInteractions(bookingMapper);
    }

    @Test
    @DisplayName("#14 时长上限：481 分钟 40001，480 分钟放行")
    void durationUpperBoundIsEnforced() {
        LocalDate date = LocalDate.now().plusDays(1);
        stubRoom("ENABLED");
        stubStore(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        stubOccupancy(List.of(), List.of());

        BizException tooLong = assertThrows(BizException.class,
                () -> roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 481));
        RoomRealtimeDetailVO allowed = roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, date, 480);

        assertEquals(ResultCode.PARAM_ERROR, tooLong.getResultCode());
        assertEquals("FREE", allowed.getCurrentStatus().getStatus());
    }

    @Test
    @DisplayName("#17 最晚可约日：today+4 放行，today+5 40001（详情与列表）")
    void bookingDateUpperBoundIsEnforced() {
        LocalDate lastAllowed = LocalDate.now().plusDays(4);
        LocalDate tooFar = LocalDate.now().plusDays(5);
        stubRoom("ENABLED");
        stubStore(LocalTime.MIDNIGHT, LocalTime.MIDNIGHT);
        stubOccupancy(List.of(), List.of());
        when(roomReadClient.requirePage(STORE_ID, 1, 1000, null, "ENABLED", null))
                .thenReturn(new PageResult<>(List.of(room(ROOM_ID, "ENABLED")), 1, 1, 1000));
        when(bookingMapper.queryOccupiedByStoreAndWindow(eq(STORE_ID), any(), any())).thenReturn(List.of());

        assertEquals(lastAllowed, roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, lastAllowed, 60).getDate());
        BizException detail = assertThrows(BizException.class,
                () -> roomRealtimeService.getRoomRealtimeDetail(ROOM_ID, tooFar, 60));
        assertEquals(ResultCode.PARAM_ERROR, detail.getResultCode());

        assertEquals(1, roomRealtimeService.listRoomRealtime(STORE_ID, lastAllowed).size());
        BizException list = assertThrows(BizException.class,
                () -> roomRealtimeService.listRoomRealtime(STORE_ID, tooFar));
        assertEquals(ResultCode.PARAM_ERROR, list.getResultCode());
    }

    @Test
    @DisplayName("#17 创建预约：today+5 40001，且在远程调用之前拦截")
    void createRejectsDateBeyondLimitBeforeRemoteCalls() {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(ROOM_ID));
        dto.setSetMealId("100");
        dto.setStartTime(LocalDate.now().plusDays(5).atTime(20, 0));

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.createBooking(7001L, dto));

        assertEquals(ResultCode.PARAM_ERROR, ex.getResultCode());
        verifyNoInteractions(roomReadClient, setMealReadClient, storeReadClient, roomTypeReadClient);
    }

    @Test
    @DisplayName("#15 非数字 ID：40001，不落到 500")
    void createRejectsNonNumericIds() {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId("abc");
        dto.setSetMealId("100");
        dto.setStartTime(LocalDate.now().plusDays(1).atTime(20, 0));

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.createBooking(7001L, dto));

        assertEquals(ResultCode.PARAM_ERROR, ex.getResultCode());
        verifyNoInteractions(roomReadClient, setMealReadClient, storeReadClient, roomTypeReadClient);
    }

    @Test
    @DisplayName("成功路径：createBooking 构建待支付预约并委托 BookingGateway 编排")
    void createDelegatesToGatewayAndAssemblesVO() {
        stubCreateData();
        BookingCreatedVO vo = BookingCreatedVO.builder()
                .bookingId(9001L)
                .bookingNo("BK9001")
                .orderId(88L)
                .orderNo("ORD88")
                .bookingStatus("PENDING_PAYMENT")
                .paymentStatus("UNPAID")
                .payableAmount(12800L)
                .build();
        when(bookingGateway.create(any())).thenReturn(BookingCreateResult.sync(vo));

        BookingCreateResult result = bookingService.createBooking(7001L, creatableDto());
        BookingCreatedVO created = result.booking();

        assertNull(result.reservationId());
        assertEquals(88L, created.getOrderId());
        assertEquals("ORD88", created.getOrderNo());
        assertEquals("PENDING_PAYMENT", created.getBookingStatus());
        assertEquals(12800L, created.getPayableAmount());

        ArgumentCaptor<BookingDO> captor = ArgumentCaptor.forClass(BookingDO.class);
        verify(bookingGateway).create(captor.capture());
        BookingDO booking = captor.getValue();
        assertEquals(7001L, booking.getCustomerId());
        assertEquals("测试门店", booking.getStoreName());
        assertEquals("V01", booking.getRoomName());
        assertEquals("测试套餐", booking.getSetMealName());
        assertEquals(12800L, booking.getPackagePrice());
        assertEquals(120, booking.getDurationMinutes());
        assertEquals("PENDING_PAYMENT", booking.getBookingStatus());
    }

    // ==================== M6-27 / V4-2 creation-status ====================

    private static BookingDO storedBooking(long bookingId, long customerId) {
        return BookingDO.builder()
                .id(bookingId)
                .bookingNo("BK202612190001")
                .customerId(customerId)
                .roomId(ROOM_ID)
                .bookingStatus("PENDING_PAYMENT")
                .startTime(LocalDateTime.now().plusDays(1).withHour(20).withMinute(0).withSecond(0).withNano(0))
                .endTime(LocalDateTime.now().plusDays(1).withHour(22).withMinute(0).withSecond(0).withNano(0))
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

    @Test
    @DisplayName("creation-status：DB 存在且本人 → SUCCESS + BookingCreatedVO")
    void creationStatusDbSuccess() {
        BookingDO booking = storedBooking(9001L, 7001L);
        when(bookingMapper.selectById(9001L)).thenReturn(booking);
        when(orderService.getByBookingId(9001L)).thenReturn(orderOf(88L));

        BookingCreationStatusVO vo = bookingService.getCreationStatus(7001L, "9001");

        assertEquals("SUCCESS", vo.getStatus());
        assertNotNull(vo.getBooking());
        assertEquals(9001L, vo.getBooking().getBookingId());
        assertEquals(88L, vo.getBooking().getOrderId());
        assertNull(vo.getCode());
        assertNull(vo.getMessage());
        verifyNoInteractions(reservationStatusStore);
    }

    @Test
    @DisplayName("creation-status：DB 存在但非本人 → 40302")
    void creationStatusDbOtherCustomerForbidden() {
        when(bookingMapper.selectById(9001L)).thenReturn(storedBooking(9001L, 7002L));

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.getCreationStatus(7001L, "9001"));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
        verifyNoInteractions(orderService, reservationStatusStore);
    }

    @Test
    @DisplayName("creation-status：DB 存在但订单缺失 → FAILED 50001（不永久 PENDING）")
    void creationStatusDbOrderMissingReturnsFailed() {
        when(bookingMapper.selectById(9001L)).thenReturn(storedBooking(9001L, 7001L));
        when(orderService.getByBookingId(9001L)).thenReturn(null);

        BookingCreationStatusVO vo = bookingService.getCreationStatus(7001L, "9001");

        assertEquals("FAILED", vo.getStatus());
        assertEquals(50001, vo.getCode());
        assertEquals("订单信息缺失", vo.getMessage());
        assertNull(vo.getBooking());
    }

    @Test
    @DisplayName("creation-status：DB 不存在且 Redis 无状态（unknown id）→ PENDING")
    void creationStatusUnknownIdPending() {
        when(bookingMapper.selectById(9001L)).thenReturn(null);
        when(reservationStatusStore.get(9001L)).thenReturn(null);

        BookingCreationStatusVO vo = bookingService.getCreationStatus(7001L, "9001");

        assertEquals("PENDING", vo.getStatus());
        assertNull(vo.getBooking());
        assertNull(vo.getCode());
    }

    @Test
    @DisplayName("creation-status：Redis PENDING 本人 → PENDING")
    void creationStatusRedisPending() {
        when(bookingMapper.selectById(9001L)).thenReturn(null);
        when(reservationStatusStore.get(9001L)).thenReturn(new ReservationStatus(
                "PENDING", 7001L, null, null));

        BookingCreationStatusVO vo = bookingService.getCreationStatus(7001L, "9001");

        assertEquals("PENDING", vo.getStatus());
    }

    @Test
    @DisplayName("creation-status：Redis FAILED 本人 → FAILED + code/message")
    void creationStatusRedisFailed() {
        when(bookingMapper.selectById(9001L)).thenReturn(null);
        when(reservationStatusStore.get(9001L)).thenReturn(new ReservationStatus(
                "FAILED", 7001L, 40901, "预约时间区间冲突"));

        BookingCreationStatusVO vo = bookingService.getCreationStatus(7001L, "9001");

        assertEquals("FAILED", vo.getStatus());
        assertEquals(40901, vo.getCode());
        assertEquals("预约时间区间冲突", vo.getMessage());
        assertNull(vo.getBooking());
    }

    @Test
    @DisplayName("creation-status：Redis 状态非本人（PENDING/FAILED）→ 40302")
    void creationStatusRedisOtherCustomerForbidden() {
        when(bookingMapper.selectById(9001L)).thenReturn(null);
        when(reservationStatusStore.get(9001L)).thenReturn(new ReservationStatus(
                "FAILED", 7002L, 40901, "冲突"));

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.getCreationStatus(7001L, "9001"));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
    }

    @Test
    @DisplayName("creation-status：reservationId 非数字 → 40001")
    void creationStatusNonNumericParamError() {
        BizException ex = assertThrows(BizException.class,
                () -> bookingService.getCreationStatus(7001L, "abc"));

        assertEquals(ResultCode.PARAM_ERROR, ex.getResultCode());
        verifyNoInteractions(bookingMapper, reservationStatusStore);
    }

    @Test
    @DisplayName("#16 预约状态白名单：非法值 40001，且不查库")
    void pageBookingsRejectUnknownStatus() {
        UserContext.LoginUser headquarter = new UserContext.LoginUser(2L, "STAFF", 1, null);

        BizException mine = assertThrows(BizException.class,
                () -> bookingService.pageMyBookings(7001L, 1, 10, "BOGUS"));
        BizException manage = assertThrows(BizException.class,
                () -> bookingService.pageManageBookings(headquarter, 1, 10, STORE_ID, "BOGUS", null));

        assertEquals(ResultCode.PARAM_ERROR, mine.getResultCode());
        assertEquals(ResultCode.PARAM_ERROR, manage.getResultCode());
        verifyNoInteractions(bookingMapper);
    }

    private BookingCreateDTO creatableDto() {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(LocalDate.now().plusDays(1).atTime(20, 0));
        return dto;
    }

    private void stubCreateData() {
        when(setMealReadClient.requireById(SET_MEAL_ID)).thenReturn(new SetMealReadDTO(
                SET_MEAL_ID, "测试套餐", 12800L, 120, "ON_SALE", List.of(ROOM_TYPE_ID)));
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room(ROOM_ID, "ENABLED"));
        when(storeReadClient.requireById(STORE_ID))
                .thenReturn(store(LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID))
                .thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
    }

    private void stubRoom(String status) {
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room(ROOM_ID, status));
    }

    private void stubStore(LocalTime openTime, LocalTime closeTime) {
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store(openTime, closeTime));
    }

    private void stubOccupancy(List<OccupiedIntervalVO> displayWindow,
                               List<OccupiedIntervalVO> currentWindow) {
        when(bookingMapper.queryOccupiedByRoomAndWindow(eq(ROOM_ID), any(), any()))
                .thenAnswer(invocation -> {
                    LocalDateTime windowStart = invocation.getArgument(1);
                    LocalDateTime windowEnd = invocation.getArgument(2);
                    return windowStart.equals(windowEnd) ? currentWindow : displayWindow;
                });
    }

    private static RoomReadDTO room(long id, String status) {
        return new RoomReadDTO(id, STORE_ID, ROOM_TYPE_ID, "V01", status, "小包", 4, 2, 4);
    }

    private static StoreReadDTO store(LocalTime openTime, LocalTime closeTime) {
        return new StoreReadDTO(STORE_ID, "测试门店", "杭州市", "西湖区", "测试路1号", "0571-00000000",
                "OPEN", openTime, closeTime);
    }

    private static OccupiedIntervalVO occupied(LocalDateTime start, LocalDateTime end, String status) {
        OccupiedIntervalVO vo = new OccupiedIntervalVO();
        vo.setStartTime(start);
        vo.setEndTime(end);
        vo.setBookingStatus(status);
        return vo;
    }

    private static BookingDO occupiedDo(long roomId, LocalDateTime start, LocalDateTime end, String status) {
        BookingDO booking = new BookingDO();
        booking.setRoomId(roomId);
        booking.setStartTime(start);
        booking.setEndTime(end);
        booking.setBookingStatus(status);
        return booking;
    }

    private static LocalDateTime floorHalfHour(LocalDateTime time) {
        return time.withMinute(time.getMinute() / 30 * 30).withSecond(0).withNano(0);
    }
}
