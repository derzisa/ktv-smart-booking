package com.ktv.transaction.integration;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.seat.RedisSeatDao;
import com.ktv.transaction.booking.seat.RedisSeatKeys;
import com.ktv.transaction.booking.record.SeatMember;
import com.ktv.transaction.booking.seat.SeatTimeUtil;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import com.ktv.transaction.order.service.OrderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V3 lua 模式集成测试（真实 MySQL + 真实 Redis）：
 * 创建成功写正式占位、取消移除、DB 否决撤销 hold、支付成功 expiresAt 清零。
 */
@SpringBootTest(properties = "booking.seat.mode=lua")
@DisplayName("lua 模式写时同步")
class SeatAllocationLuaIntegrationTest extends AbstractTransactionDbTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private OrderService orderService;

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
    @DisplayName("创建成功写正式占位且不残留 hold；取消后移除正式占位")
    void createWritesSeatAndCancelRemovesIt() {
        LocalDateTime start = tomorrowAt(20);
        BookingCreatedVO created = bookingService.createBooking(CUSTOMER_A, dto(start)).booking();
        assertNotNull(created.getBookingId());

        // 1、正式占位已写入：member = endMs|bookingId|expiresAtMs，PENDING 时 expiresAtMs > 0
        Set<String> seats = syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID));
        assertEquals(1, seats.size());
        SeatMember member = seats.stream().map(SeatMember::parse).findFirst().orElseThrow();
        assertEquals(String.valueOf(created.getBookingId()), member.id());
        assertEquals(SeatTimeUtil.toMillis(start.plusMinutes(DURATION_MINUTES)), member.endMs());
        assertTrue(member.expiresAtMs() > System.currentTimeMillis(), "PENDING 新单 expiresAtMs 应为未来时间");
        // 2、hold 已转正删除
        Set<String> holds = redisTemplate.opsForZSet().range(RedisSeatKeys.holdKey(TEST_ROOM_ID), 0, -1);
        assertTrue(holds == null || holds.isEmpty(), "转正后 hold 必须为空");

        // 3、取消成功后正式占位移除
        bookingService.cancelBooking(CUSTOMER_A, created.getBookingId());
        assertTrue(syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID)).isEmpty());
    }

    @Test
    @DisplayName("DB 否决（座位表漂移场景）：Lua 放行占位 → DB 40901 → hold 被撤销，无正式占位残留")
    void dbRejectReleasesHold() {
        LocalDateTime start = tomorrowAt(21);
        // 只写 DB 不写 Redis，模拟座位表漏同步：Lua 看不到占用会先占位成功，最终由 DB 终审拒绝
        insertBooking(CUSTOMER_B, TEST_STORE_ID, TEST_ROOM_ID, "CONFIRMED", start,
                start.plusMinutes(DURATION_MINUTES), null);

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.createBooking(CUSTOMER_A, dto(start)));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        Set<String> holds = redisTemplate.opsForZSet().range(RedisSeatKeys.holdKey(TEST_ROOM_ID), 0, -1);
        assertTrue(holds == null || holds.isEmpty(), "DB 否决后 hold 必须被撤销，不能残留挡后续请求");
        assertTrue(syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID)).isEmpty(),
                "DB 失败不应写入正式占位");
        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID));
    }

    @Test
    @DisplayName("支付成功：正式占位 expiresAt 清零（CONFIRMED 不再被当成过期 pending）")
    void payRefreshesSeatExpiresAtToZero() {
        LocalDateTime start = tomorrowAt(20);
        BookingCreatedVO created = bookingService.createBooking(CUSTOMER_A, dto(start)).booking();

        orderService.payOrder(CUSTOMER_A, created.getOrderId());

        Set<String> seats = syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID));
        assertEquals(1, seats.size());
        SeatMember member = seats.stream().map(SeatMember::parse).findFirst().orElseThrow();
        assertEquals(0L, member.expiresAtMs(), "支付成功后正式占位 expiresAtMs 必须为 0");
        assertEquals("CONFIRMED", bookingStatus(created.getBookingId()));
    }

    private static BookingCreateDTO dto(LocalDateTime start) {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(start);
        return dto;
    }
}
