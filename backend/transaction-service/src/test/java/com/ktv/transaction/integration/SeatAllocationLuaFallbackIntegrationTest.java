package com.ktv.transaction.integration;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.seat.SeatJudgeMode;
import com.ktv.transaction.booking.seat.SeatStrategy;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * V3 Redis 宕机降级（lua 模式，Redis 端口指向不存在的 6399）：
 * 座位层回退 DB 路径（seatPath=db-fallback），预约仍正确创建/拒绝，无 500。
 */
@SpringBootTest(properties = {
        "booking.seat.mode=lua",
        "spring.data.redis.port=6399"
})
@DisplayName("lua 模式 Redis 宕机回退")
class SeatAllocationLuaFallbackIntegrationTest extends AbstractTransactionDbTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private SeatStrategy seatStrategy;

    @Test
    @DisplayName("Redis 不可用：lua 模式自动降级 DB 路径，下单成功，重复预约仍 40901")
    void luaModeFallsBackToDb() {
        LocalDateTime start = tomorrowAt(20);

        assertEquals(SeatJudgeMode.LUA, seatStrategy.getMode());

        BookingCreatedVO created = bookingService.createBooking(CUSTOMER_A, dto(start)).booking();
        assertNotNull(created.getBookingId());
        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID));

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.createBooking(CUSTOMER_B, dto(start)));
        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
    }

    private static BookingCreateDTO dto(LocalDateTime start) {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(start);
        return dto;
    }
}
