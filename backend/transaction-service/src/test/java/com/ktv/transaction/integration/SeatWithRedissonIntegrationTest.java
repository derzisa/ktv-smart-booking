package com.ktv.transaction.integration;

import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.seat.RedisSeatKeys;
import com.ktv.transaction.booking.seat.RedisSeatDao;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 四组合证据之一：redisson 锁 × lua 座位。
 * 创建成功 → 正式占位写入；取消成功 → 正式占位移除（行为与 guard × lua 一致）。
 */
@SpringBootTest(properties = {
        "booking.lock.mode=redisson",
        "booking.seat.mode=lua"
})
@DisplayName("redisson × lua 组合")
class SeatWithRedissonIntegrationTest extends AbstractTransactionDbTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private RedisSeatDao syncService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void cleanRedis() {
        redisTemplate.delete(List.of(RedisSeatKeys.bookedKey(TEST_ROOM_ID), RedisSeatKeys.holdKey(TEST_ROOM_ID)));
    }

    @AfterEach
    void cleanRedisAfter() {
        redisTemplate.delete(List.of(RedisSeatKeys.bookedKey(TEST_ROOM_ID), RedisSeatKeys.holdKey(TEST_ROOM_ID)));
    }

    @Test
    @DisplayName("redisson 锁 + lua 座位：创建成功写占位，取消移除")
    void redissonWithLuaSeatWorks() {
        LocalDateTime start = tomorrowAt(20);
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(start);

        BookingCreatedVO created = bookingService.createBooking(CUSTOMER_A, dto).booking();
        assertNotNull(created.getBookingId());
        assertEquals(1, syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID)).size());
        assertTrue(redisTemplate.opsForZSet().range(RedisSeatKeys.holdKey(TEST_ROOM_ID), 0, -1) == null
                || redisTemplate.opsForZSet().range(RedisSeatKeys.holdKey(TEST_ROOM_ID), 0, -1).isEmpty());

        bookingService.cancelBooking(CUSTOMER_A, created.getBookingId());
        assertTrue(syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID)).isEmpty());
    }
}
