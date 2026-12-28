package com.ktv.transaction.integration;

import com.ktv.transaction.booking.seat.SeatJudgeMode;
import com.ktv.transaction.booking.seat.SeatStrategy;
import com.ktv.transaction.booking.seat.RedisSeatKeys;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * V3 db 模式零行为变化：默认配置下不写任何座位表/hold key，下单与取消仍由 DB 完成。
 */
@DisplayName("db 模式零写入")
class SeatAllocationSqlModeTest extends AbstractTransactionDbTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private SeatStrategy seatStrategy;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void cleanRedis() {
        try {
            redisTemplate.delete(java.util.List.of(
                    RedisSeatKeys.bookedKey(TEST_ROOM_ID), RedisSeatKeys.holdKey(TEST_ROOM_ID)));
        } catch (Exception ex) {
            Assumptions.assumeTrue(false, "本地 Redis 未启动，跳过 db 模式零写入验证");
        }
    }

    @Test
    @DisplayName("db 模式：创建/取消都不产生 seat 或 hold key")
    void sqlModeWritesNoSeatData() {
        assertEquals(SeatJudgeMode.DB, seatStrategy.getMode());

        LocalDateTime start = tomorrowAt(20);
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(start);

        BookingCreatedVO created = bookingService.createBooking(CUSTOMER_A, dto).booking();
        assertFalse(Boolean.TRUE.equals(redisTemplate.hasKey(RedisSeatKeys.bookedKey(TEST_ROOM_ID))),
                "db 模式不得创建正式占位 key");
        assertFalse(Boolean.TRUE.equals(redisTemplate.hasKey(RedisSeatKeys.holdKey(TEST_ROOM_ID))),
                "db 模式不得创建 hold key");

        bookingService.cancelBooking(CUSTOMER_A, created.getBookingId());
        assertFalse(Boolean.TRUE.equals(redisTemplate.hasKey(RedisSeatKeys.bookedKey(TEST_ROOM_ID))));
        assertFalse(Boolean.TRUE.equals(redisTemplate.hasKey(RedisSeatKeys.holdKey(TEST_ROOM_ID))));
    }
}
