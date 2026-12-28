package com.ktv.transaction.booking.service.impl;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.persist.ReservationStatusStore;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.booking.vo.BookingPrecheckVO;
import com.ktv.transaction.client.RoomReadClient;
import com.ktv.transaction.client.RoomTypeReadClient;
import com.ktv.transaction.client.SetMealReadClient;
import com.ktv.transaction.client.StoreReadClient;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.RoomTypeReadDTO;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;
import com.ktv.transaction.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * M7-02（AI-1）BookingService.precheckBooking：只读预检/报价，
 * 复用 createBooking 的私有校验，业务校验结果与 createBooking 一致（同错误码/同 endTime/同金额），
 * 且不写库、不占座、不发 MQ。
 */
@DisplayName("M7-02 BookingService.precheckBooking 只读预检与校验一致性")
class BookingPrecheckTest {

    private static final long CUSTOMER_ID = 7001L;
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
    }

    @Test
    @DisplayName("预检通过：返回门店/包厢/房型/套餐/起止时间/时长/金额，只调用冲突 SQL，不写库/不占座/不发 MQ")
    void precheckSuccessReturnsQuoteWithoutSideEffects() {
        stubValidData();
        LocalDateTime start = futureStart();
        when(bookingMapper.queryConflictCount(ROOM_ID, start, start.plusMinutes(120))).thenReturn(0);

        BookingPrecheckVO vo = bookingService.precheckBooking(CUSTOMER_ID, dto(start));

        assertNotNull(vo);
        assertEquals(STORE_ID, vo.getStoreId());
        assertEquals("测试门店", vo.getStoreName());
        assertEquals(ROOM_ID, vo.getRoomId());
        assertEquals("V01", vo.getRoomName());
        assertEquals(ROOM_TYPE_ID, vo.getRoomTypeId());
        assertEquals("小包", vo.getRoomTypeName());
        assertEquals(SET_MEAL_ID, vo.getSetMealId());
        assertEquals("测试套餐", vo.getSetMealName());
        assertEquals(start, vo.getStartTime());
        assertEquals(start.plusMinutes(120), vo.getEndTime());
        assertEquals(120, vo.getDurationMinutes());
        assertEquals(12800L, vo.getPayableAmount());

        verify(bookingMapper).queryConflictCount(ROOM_ID, start, start.plusMinutes(120));
        verify(bookingMapper, never()).insert(any(BookingDO.class));
        verifyNoInteractions(bookingGateway, reservationStatusStore, orderService);
    }

    @Test
    @DisplayName("预检冲突：冲突 SQL 返回 >0 → 40901，不写库/不占座")
    void precheckConflictThrows40901() {
        stubValidData();
        LocalDateTime start = futureStart();
        when(bookingMapper.queryConflictCount(ROOM_ID, start, start.plusMinutes(120))).thenReturn(1);

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.precheckBooking(CUSTOMER_ID, dto(start)));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        verifyNoInteractions(bookingGateway, reservationStatusStore, orderService);
    }

    @Test
    @DisplayName("合法输入：precheck 的 endTime/金额/名称与 createBooking 生成的预约快照一致")
    void validInputMatchesCreateBookingSnapshot() {
        stubValidData();
        LocalDateTime start = futureStart();
        when(bookingMapper.queryConflictCount(ROOM_ID, start, start.plusMinutes(120))).thenReturn(0);
        when(bookingGateway.create(any(BookingDO.class))).thenReturn(
                BookingCreateResult.sync(BookingCreatedVO.builder().orderId(88L).orderNo("ORD88").build()));

        BookingCreateDTO dto = dto(start);
        BookingPrecheckVO precheck = bookingService.precheckBooking(CUSTOMER_ID, dto);
        BookingCreateResult created = bookingService.createBooking(CUSTOMER_ID, dto);

        ArgumentCaptor<BookingDO> captor = ArgumentCaptor.forClass(BookingDO.class);
        verify(bookingGateway).create(captor.capture());
        BookingDO booking = captor.getValue();

        assertNotNull(created.booking());
        assertEquals(booking.getStartTime(), precheck.getStartTime());
        assertEquals(booking.getEndTime(), precheck.getEndTime());
        assertEquals(booking.getPackagePrice(), precheck.getPayableAmount());
        assertEquals(booking.getDurationMinutes(), precheck.getDurationMinutes());
        assertEquals(booking.getStoreName(), precheck.getStoreName());
        assertEquals(booking.getRoomName(), precheck.getRoomName());
        assertEquals(booking.getRoomTypeName(), precheck.getRoomTypeName());
        assertEquals(booking.getSetMealName(), precheck.getSetMealName());
    }

    // ------------------------------ 与 createBooking 校验一致性 ------------------------------

    @Test
    @DisplayName("开始时间非整分钟：precheck 与 createBooking 同为 40001「开始时间必须为整分钟」")
    void nonWholeMinuteSameError() {
        LocalDateTime start = futureStart().plusSeconds(30);
        assertSameError(dto(start), ResultCode.PARAM_ERROR, "开始时间必须为整分钟");
        verifyNoInteractions(setMealReadClient, roomReadClient, storeReadClient,
                roomTypeReadClient, bookingMapper, bookingGateway);
    }

    @Test
    @DisplayName("开始时间已过去：precheck 与 createBooking 同为 40906")
    void pastStartSameError() {
        LocalDateTime start = LocalDateTime.now().minusDays(1).withHour(20).withMinute(0).withSecond(0).withNano(0);
        assertSameError(dto(start), ResultCode.BOOKING_START_IN_PAST, null);
        verifyNoInteractions(setMealReadClient, roomReadClient, storeReadClient,
                roomTypeReadClient, bookingMapper, bookingGateway);
    }

    @Test
    @DisplayName("超过 today+4：precheck 与 createBooking 同为 40001")
    void tooFarStartSameError() {
        LocalDateTime start = LocalDate.now().plusDays(5).atTime(20, 0);
        assertSameError(dto(start), ResultCode.PARAM_ERROR, null);
        verifyNoInteractions(setMealReadClient, roomReadClient, storeReadClient,
                roomTypeReadClient, bookingMapper, bookingGateway);
    }

    @Test
    @DisplayName("包厢ID非数字：precheck 与 createBooking 同为 40001「包厢ID必须为数字」")
    void nonNumericRoomIdSameError() {
        BookingCreateDTO dto = dto(futureStart());
        dto.setRoomId("abc");
        assertSameError(dto, ResultCode.PARAM_ERROR, "包厢ID必须为数字");
    }

    @Test
    @DisplayName("套餐ID非数字：precheck 与 createBooking 同为 40001「套餐ID必须为数字」")
    void nonNumericSetMealIdSameError() {
        BookingCreateDTO dto = dto(futureStart());
        dto.setSetMealId("abc");
        assertSameError(dto, ResultCode.PARAM_ERROR, "套餐ID必须为数字");
    }

    @Test
    @DisplayName("套餐不存在（Feign 404）：precheck 与 createBooking 同为 40401")
    void setMealNotFoundSameError() {
        when(setMealReadClient.requireById(SET_MEAL_ID)).thenThrow(new BizException(ResultCode.NOT_FOUND));
        assertSameError(dto(futureStart()), ResultCode.NOT_FOUND, null);
    }

    @Test
    @DisplayName("包厢不存在（Feign 404）：precheck 与 createBooking 同为 40401")
    void roomNotFoundSameError() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenThrow(new BizException(ResultCode.NOT_FOUND));
        assertSameError(dto(futureStart()), ResultCode.NOT_FOUND, null);
    }

    @Test
    @DisplayName("门店不存在（Feign 404）：precheck 与 createBooking 同为 40401")
    void storeNotFoundSameError() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenThrow(new BizException(ResultCode.NOT_FOUND));
        assertSameError(dto(futureStart()), ResultCode.NOT_FOUND, null);
    }

    @Test
    @DisplayName("房型不存在（Feign 404）：precheck 与 createBooking 同为 40401")
    void roomTypeNotFoundSameError() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenThrow(new BizException(ResultCode.NOT_FOUND));
        assertSameError(dto(futureStart()), ResultCode.NOT_FOUND, null);
    }

    @Test
    @DisplayName("套餐未上架：precheck 与 createBooking 同为 40902")
    void setMealOffSaleSameError() {
        when(setMealReadClient.requireById(SET_MEAL_ID)).thenReturn(new SetMealReadDTO(
                SET_MEAL_ID, "测试套餐", 12800L, 120, "OFF_SALE", List.of(ROOM_TYPE_ID)));
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
        assertSameError(dto(futureStart()), ResultCode.STATUS_NOT_ALLOWED, null);
    }

    @Test
    @DisplayName("套餐不适用该房型：precheck 与 createBooking 同为 40902")
    void setMealRoomTypeMismatchSameError() {
        stubValidSetMealWithRoomTypes(List.of(9999L));
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
        assertSameError(dto(futureStart()), ResultCode.STATUS_NOT_ALLOWED, null);
    }

    @Test
    @DisplayName("包厢未启用：precheck 与 createBooking 同为 40902")
    void roomDisabledSameError() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("DISABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
        assertSameError(dto(futureStart()), ResultCode.STATUS_NOT_ALLOWED, null);
    }

    @Test
    @DisplayName("门店未营业：precheck 与 createBooking 同为 40905")
    void storeClosedSameError() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("CLOSED", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
        assertSameError(dto(futureStart()), ResultCode.STORE_NOT_OPEN, null);
    }

    @Test
    @DisplayName("开始时间在营业时间外：precheck 与 createBooking 同为 40905")
    void outsideBusinessHoursSameError() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
        LocalDateTime start = LocalDate.now().plusDays(1).atTime(9, 0);
        assertSameError(dto(start), ResultCode.STORE_NOT_OPEN, null);
    }

    @Test
    @DisplayName("结束时间超出营业时间：precheck 与 createBooking 同为 40905")
    void endBeyondCloseSameError() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID)).thenReturn(store("OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
        LocalDateTime start = LocalDate.now().plusDays(1).atTime(1, 0);
        assertSameError(dto(start), ResultCode.STORE_NOT_OPEN, null);
    }

    // ------------------------------ helpers ------------------------------

    private void assertSameError(BookingCreateDTO dto, ResultCode expected, String expectedMessage) {
        BizException precheckEx = assertThrows(BizException.class,
                () -> bookingService.precheckBooking(CUSTOMER_ID, dto));
        BizException createEx = assertThrows(BizException.class,
                () -> bookingService.createBooking(CUSTOMER_ID, dto));

        assertEquals(expected, precheckEx.getResultCode());
        assertEquals(expected, createEx.getResultCode());
        assertEquals(createEx.getMessage(), precheckEx.getMessage());
        if (expectedMessage != null) {
            assertEquals(expectedMessage, precheckEx.getMessage());
        }
    }

    private void stubValidData() {
        stubValidSetMeal();
        when(roomReadClient.requireById(ROOM_ID)).thenReturn(room("ENABLED"));
        when(storeReadClient.requireById(STORE_ID))
                .thenReturn(store("OPEN", LocalTime.of(10, 0), LocalTime.of(2, 0)));
        when(roomTypeReadClient.requireById(ROOM_TYPE_ID)).thenReturn(new RoomTypeReadDTO(ROOM_TYPE_ID, "小包", 2, 6));
    }

    private void stubValidSetMeal() {
        stubValidSetMealWithRoomTypes(List.of(ROOM_TYPE_ID));
    }

    private void stubValidSetMealWithRoomTypes(List<Long> roomTypeIds) {
        when(setMealReadClient.requireById(SET_MEAL_ID)).thenReturn(new SetMealReadDTO(
                SET_MEAL_ID, "测试套餐", 12800L, 120, "ON_SALE", roomTypeIds));
    }

    private static BookingCreateDTO dto(LocalDateTime startTime) {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(startTime);
        return dto;
    }

    private static LocalDateTime futureStart() {
        return LocalDate.now().plusDays(1).atTime(20, 0);
    }

    private static RoomReadDTO room(String status) {
        return new RoomReadDTO(ROOM_ID, STORE_ID, ROOM_TYPE_ID, "V01", status, "小包", 4, 2, 4);
    }

    private static StoreReadDTO store(String status, LocalTime openTime, LocalTime closeTime) {
        return new StoreReadDTO(STORE_ID, "测试门店", "杭州市", "西湖区", "测试路1号", "0571-00000000",
                status, openTime, closeTime);
    }

}
