package com.ktv.transaction.booking.controller;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreationAcceptedVO;
import com.ktv.transaction.booking.vo.BookingCreationStatusVO;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Controller 分支单测：默认 sync → 200 + BookingCreatedVO；async 受理 → 202 + BookingCreationAcceptedVO；
 * creation-status 透传；未登录 40101。
 */
@DisplayName("BookingController 200/202 与 creation-status")
class BookingControllerTest {

    private BookingService bookingService;
    private BookingController controller;

    @BeforeEach
    void setUp() {
        bookingService = mock(BookingService.class);
        controller = new BookingController(bookingService);
        UserContext.set(new UserContext.LoginUser(7001L, "CUSTOMER", 0, null));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    @DisplayName("sync：HTTP 200 + Result.ok(BookingCreatedVO)")
    void syncReturns200WithBookingCreated() {
        BookingCreatedVO vo = BookingCreatedVO.builder().bookingId(1001L).orderId(88L).build();
        BookingCreateDTO dto = new BookingCreateDTO();
        when(bookingService.createBooking(7001L, dto)).thenReturn(BookingCreateResult.sync(vo));

        ResponseEntity<Result<?>> response = controller.createBooking(dto);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(vo, response.getBody().getData());
        assertEquals(0, response.getBody().getCode());
    }

    @Test
    @DisplayName("async 受理：HTTP 202 + BookingCreationAcceptedVO(reservationId, PENDING)")
    void acceptedReturns202WithReservationId() {
        BookingCreateDTO dto = new BookingCreateDTO();
        when(bookingService.createBooking(7001L, dto)).thenReturn(BookingCreateResult.accepted("9001"));

        ResponseEntity<Result<?>> response = controller.createBooking(dto);

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        BookingCreationAcceptedVO data = assertInstanceOf(BookingCreationAcceptedVO.class, response.getBody().getData());
        assertEquals("9001", data.getReservationId());
        assertEquals("PENDING", data.getStatus());
    }

    @Test
    @DisplayName("creation-status：透传 Service 返回的状态 VO")
    void creationStatusDelegatesToService() {
        BookingCreationStatusVO status = BookingCreationStatusVO.failed(40901, "预约时间区间冲突");
        when(bookingService.getCreationStatus(7001L, "9001")).thenReturn(status);

        Result<BookingCreationStatusVO> result = controller.getCreationStatus("9001");

        assertSame(status, result.getData());
        assertEquals("FAILED", result.getData().getStatus());
    }

    @Test
    @DisplayName("未登录：createBooking / creation-status 均 40101")
    void unauthenticatedReturns40101() {
        UserContext.clear();

        BizException create = assertThrows(BizException.class, () -> controller.createBooking(new BookingCreateDTO()));
        BizException status = assertThrows(BizException.class, () -> controller.getCreationStatus("9001"));

        assertEquals(ResultCode.UNAUTHORIZED, create.getResultCode());
        assertEquals(ResultCode.UNAUTHORIZED, status.getResultCode());
    }
}
