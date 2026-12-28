package com.ktv.transaction.integration;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 清洁缓冲对称生效。
 * 相邻区间 [14:00,16:00) 与 [16:00,18:00) 无论先建哪一侧都必须冲突；
 * 隔开 3 分钟以上的 [16:03,18:03) 可以共存。
 */
@DisplayName("3 分钟清洁缓冲对称")
class BookingBufferSymmetryTest extends AbstractTransactionDbTest {

    @Autowired
    private BookingService bookingService;

    @Test
    @DisplayName("先建前段 [14:00,16:00) 再建后段 [16:00,18:00)：40901")
    void conflictWhenEarlierBookingCreatedFirst() {
        create(14, 0);

        BizException ex = assertThrows(BizException.class, () -> create(16, 0));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
    }

    @Test
    @DisplayName("先建后段 [16:00,18:00) 再建前段 [14:00,16:00)：40901（修复前可共存）")
    void conflictWhenLaterBookingCreatedFirst() {
        create(16, 0);

        BizException ex = assertThrows(BizException.class, () -> create(14, 0));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
    }

    @Test
    @DisplayName("隔 3 分钟：[14:00,16:00) 与 [16:03,18:03) 可共存")
    void threeMinuteGapAllowsBoth() {
        create(14, 0);
        create(16, 3);

        assertEquals(2, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID));
    }

    private void create(int hour, int minute) {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(tomorrowAt(hour).withMinute(minute));
        bookingService.createBooking(CUSTOMER_A, dto);
    }
}
