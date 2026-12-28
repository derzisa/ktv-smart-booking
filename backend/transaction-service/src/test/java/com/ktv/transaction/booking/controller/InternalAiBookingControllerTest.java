package com.ktv.transaction.booking.controller;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.dto.InternalAiBookingCreateRequest;
import com.ktv.transaction.booking.dto.InternalAiCustomerRequest;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.service.RoomRealtimeService;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.booking.vo.BookingPrecheckVO;
import com.ktv.transaction.booking.vo.BookingVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * InternalAiBookingController 单测：6 个 /internal/ai/** 薄接口委托正确、异常原样冒泡、路径不在 /api/** 下。
 */
@DisplayName("InternalAiBookingController 内部预约接口")
class InternalAiBookingControllerTest {

    private static final long CUSTOMER_ID = 7001L;
    private static final long BOOKING_ID = 9001L;
    private static final long STORE_ID = 1001L;
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 25, 20, 0);

    private BookingService bookingService;
    private RoomRealtimeService roomRealtimeService;
    private InternalAiBookingController controller;

    @BeforeEach
    void setUp() {
        bookingService = mock(BookingService.class);
        roomRealtimeService = mock(RoomRealtimeService.class);
        controller = new InternalAiBookingController(bookingService, roomRealtimeService);
    }

    private static InternalAiBookingCreateRequest createRequest() {
        return new InternalAiBookingCreateRequest(CUSTOMER_ID, "2001", "4001", START);
    }

    @Test
    @DisplayName("类路径 /internal/ai（不在 /api/** 下）；6 个接口方法与路径齐全")
    void mappingsMatchInternalContract() throws Exception {
        RequestMapping classMapping = InternalAiBookingController.class.getAnnotation(RequestMapping.class);
        assertNotNull(classMapping);
        assertEquals("/internal/ai", classMapping.value()[0]);

        // 方法级路径相对类级 /internal/ai
        assertPath("precheck", "/bookings/precheck", PostMapping.class);
        assertPath("create", "/bookings", PostMapping.class);
        assertPath("cancel", "/bookings/{bookingId}/cancel", PostMapping.class);
        assertPath("getMyBooking", "/bookings/{bookingId}", GetMapping.class);
        assertPath("listMyBookings", "/bookings", GetMapping.class);
        assertPath("listRoomRealtime", "/room-realtime", GetMapping.class);
    }

    @Test
    @DisplayName("precheck：转交 BookingService.precheckBooking(customerId, dto) 并返回预检 VO")
    void precheckDelegates() {
        BookingPrecheckVO vo = BookingPrecheckVO.builder().storeName("测试门店").payableAmount(5900L).build();
        when(bookingService.precheckBooking(eq(CUSTOMER_ID), any(BookingCreateDTO.class))).thenReturn(vo);

        Result<BookingPrecheckVO> result = controller.precheck(createRequest());

        assertEquals(0, result.getCode());
        assertSame(vo, result.getData());
        ArgumentCaptor<BookingCreateDTO> captor = ArgumentCaptor.forClass(BookingCreateDTO.class);
        verify(bookingService).precheckBooking(eq(CUSTOMER_ID), captor.capture());
        assertEquals("2001", captor.getValue().getRoomId());
        assertEquals("4001", captor.getValue().getSetMealId());
        assertEquals(START, captor.getValue().getStartTime());
    }

    @Test
    @DisplayName("create：转交 createBooking 并恒返回 BookingCreateResult（sync booking / async reservationId）")
    void createDelegates() {
        BookingCreatedVO booking = BookingCreatedVO.builder().bookingId(BOOKING_ID).bookingNo("BK9001").build();
        BookingCreateResult sync = BookingCreateResult.sync(booking);
        when(bookingService.createBooking(eq(CUSTOMER_ID), any(BookingCreateDTO.class))).thenReturn(sync);

        Result<BookingCreateResult> syncResult = controller.create(createRequest());
        assertEquals(0, syncResult.getCode());
        assertSame(booking, syncResult.getData().booking());
        assertEquals(null, syncResult.getData().reservationId());

        BookingCreateResult accepted = BookingCreateResult.accepted("8001");
        when(bookingService.createBooking(eq(CUSTOMER_ID), any(BookingCreateDTO.class))).thenReturn(accepted);
        Result<BookingCreateResult> asyncResult = controller.create(createRequest());
        assertEquals("8001", asyncResult.getData().reservationId());
        assertEquals(null, asyncResult.getData().booking());
    }

    @Test
    @DisplayName("cancel：转交 cancelBooking(customerId, bookingId)，返回 data=null")
    void cancelDelegates() {
        Result<Void> result = controller.cancel(BOOKING_ID, new InternalAiCustomerRequest(CUSTOMER_ID));

        assertEquals(0, result.getCode());
        assertEquals(null, result.getData());
        verify(bookingService).cancelBooking(CUSTOMER_ID, BOOKING_ID);
    }

    @Test
    @DisplayName("getMyBooking：转交 getMyBooking(customerId, bookingId)")
    void getMyBookingDelegates() {
        BookingVO vo = new BookingVO();
        vo.setBookingId(BOOKING_ID);
        when(bookingService.getMyBooking(CUSTOMER_ID, BOOKING_ID)).thenReturn(vo);

        Result<BookingVO> result = controller.getMyBooking(BOOKING_ID, CUSTOMER_ID);

        assertSame(vo, result.getData());
        verify(bookingService).getMyBooking(CUSTOMER_ID, BOOKING_ID);
    }

    @Test
    @DisplayName("listMyBookings：转交 pageMyBookings(customerId, 1, limit, status)")
    void listMyBookingsDelegates() {
        PageResult<BookingVO> page = new PageResult<>(List.of(), 0, 1, 8);
        when(bookingService.pageMyBookings(CUSTOMER_ID, 1, 8, "PENDING_PAYMENT")).thenReturn(page);

        Result<PageResult<BookingVO>> result = controller.listMyBookings(CUSTOMER_ID, "PENDING_PAYMENT", 8);

        assertSame(page, result.getData());
        verify(bookingService).pageMyBookings(CUSTOMER_ID, 1, 8, "PENDING_PAYMENT");
    }

    @Test
    @DisplayName("listRoomRealtime：转交 listRoomRealtime(storeId, date)")
    void listRoomRealtimeDelegates() {
        LocalDate date = LocalDate.of(2026, 12, 25);
        List<RoomRealtimeVO> list = List.of(new RoomRealtimeVO());
        when(roomRealtimeService.listRoomRealtime(STORE_ID, date)).thenReturn(list);

        Result<List<RoomRealtimeVO>> result = controller.listRoomRealtime(STORE_ID, date);

        assertSame(list, result.getData());
        verify(roomRealtimeService).listRoomRealtime(STORE_ID, date);
    }

    @Test
    @DisplayName("业务异常原样冒泡（不吞、不改码）：precheck 40901、cancel 40302")
    void businessExceptionsPropagate() {
        when(bookingService.precheckBooking(eq(CUSTOMER_ID), any(BookingCreateDTO.class)))
                .thenThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT));
        BizException conflict = assertThrows(BizException.class, () -> controller.precheck(createRequest()));
        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, conflict.getResultCode());
        assertEquals("预约时间区间冲突", conflict.getMessage());

        org.mockito.Mockito.doThrow(new BizException(ResultCode.DATA_SCOPE_DENIED))
                .when(bookingService).cancelBooking(CUSTOMER_ID, BOOKING_ID);
        BizException denied = assertThrows(BizException.class,
                () -> controller.cancel(BOOKING_ID, new InternalAiCustomerRequest(CUSTOMER_ID)));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());
    }

    private static void assertPath(String methodName, String path, Class<? extends java.lang.annotation.Annotation> ann) throws Exception {
        Method method = java.util.Arrays.stream(InternalAiBookingController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(methodName)).findFirst().orElseThrow();
        java.lang.annotation.Annotation mapping = method.getAnnotation(ann);
        assertNotNull(mapping, methodName + " 缺少 " + ann.getSimpleName());
        String[] values = ann == PostMapping.class
                ? ((PostMapping) mapping).value() : ((GetMapping) mapping).value();
        assertTrue(java.util.Arrays.asList(values).contains(path), methodName + " path 不符: " + path);
    }
}
