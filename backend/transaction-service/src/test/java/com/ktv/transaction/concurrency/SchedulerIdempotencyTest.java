package com.ktv.transaction.concurrency;

import com.ktv.transaction.booking.scheduler.BookingSchedulerTxService;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 调度幂等：重复执行到点开门 / 超时关单 / 到点完成，条件更新与 device_event 唯一键保证只生效一次。
 */
@DisplayName("并发：调度任务重复执行幂等")
class SchedulerIdempotencyTest extends AbstractTransactionDbTest {

    @Autowired
    private BookingSchedulerTxService schedulerTxService;

    @Test
    @DisplayName("到点开门重复执行：device_event 恰好 1 条")
    void openDoorIsIdempotent() {
        LocalDateTime now = LocalDateTime.now();
        long bookingId = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "CONFIRMED",
                now.minusMinutes(5), now.plusMinutes(55), null);

        assertTrue(schedulerTxService.openDoor(bookingId, TEST_ROOM_ID));
        assertFalse(schedulerTxService.openDoor(bookingId, TEST_ROOM_ID));
        assertEquals(1, count("SELECT COUNT(*) FROM device_event WHERE booking_id = ? AND deleted = 0", bookingId));
        assertEquals("IN_USE", bookingStatus(bookingId));

        // 人为把状态打回 CONFIRMED 再执行一次：唯一键兜底，事件仍只有 1 条
        jdbc.update("UPDATE booking SET booking_status = 'CONFIRMED' WHERE id = ?", bookingId);
        assertTrue(schedulerTxService.openDoor(bookingId, TEST_ROOM_ID));
        assertEquals(1, count("SELECT COUNT(*) FROM device_event WHERE booking_id = ? AND deleted = 0", bookingId));
        assertEquals("IN_USE", bookingStatus(bookingId));
    }

    @Test
    @DisplayName("超时关单重复执行：预约只 EXPIRED 一次，订单只 CLOSED 一次")
    void expireIsIdempotent() {
        LocalDateTime now = LocalDateTime.now();
        long bookingId = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "PENDING_PAYMENT",
                now.plusMinutes(30), now.plusMinutes(150), now.minusMinutes(5));
        long orderId = insertOrder(bookingId, CUSTOMER_A, "PENDING_PAYMENT");

        assertTrue(schedulerTxService.expire(bookingId, TEST_ROOM_ID));
        assertFalse(schedulerTxService.expire(bookingId, TEST_ROOM_ID));
        assertEquals("EXPIRED", bookingStatus(bookingId));
        assertEquals("CLOSED", paymentStatus(orderId));
    }

    @Test
    @DisplayName("到点完成重复执行：只 COMPLETED 一次")
    void completeIsIdempotent() {
        LocalDateTime now = LocalDateTime.now();
        long bookingId = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "IN_USE",
                now.minusMinutes(125), now.minusMinutes(5), null);

        assertTrue(schedulerTxService.complete(bookingId));
        assertFalse(schedulerTxService.complete(bookingId));
        assertEquals("COMPLETED", bookingStatus(bookingId));
    }
}
