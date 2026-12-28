package com.ktv.transaction.integration;

import com.ktv.transaction.booking.record.RebuildResult;
import com.ktv.transaction.booking.record.SeatMember;
import com.ktv.transaction.booking.seat.RedisSeatDao;
import com.ktv.transaction.booking.seat.RedisSeatKeys;
import com.ktv.transaction.booking.seat.RedisSeatRebuildService;
import com.ktv.transaction.booking.seat.SeatTimeUtil;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V3 重建器集成测试（真实 MySQL + 真实 Redis）：
 * 22 条不同状态/过期/边界/删除标记的数据，重建后 Redis 与 DB 有效占用差异 = 0；
 * 重复重建幂等；SCAN 不误删锁 key。
 */
@DisplayName("座位表重建器")
class SeatTableRebuildIntegrationTest extends AbstractTransactionDbTest {

    @Autowired
    private RedisSeatRebuildService rebuildService;

    @Autowired
    private RedisSeatDao syncService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    private LocalDate tomorrow;

    @BeforeEach
    void setUpRedisAndDate() {
        tomorrow = LocalDate.now().plusDays(1);
        redisTemplate.delete(List.of(
                RedisSeatKeys.bookedKey(TEST_ROOM_ID), RedisSeatKeys.holdKey(TEST_ROOM_ID),
                RedisSeatKeys.bookedKey(OTHER_ROOM_ID), RedisSeatKeys.holdKey(OTHER_ROOM_ID),
                "ktv:booking:lock:" + TEST_ROOM_ID));
    }

    @AfterEach
    void cleanRedis() {
        redisTemplate.delete(List.of(
                RedisSeatKeys.bookedKey(TEST_ROOM_ID), RedisSeatKeys.holdKey(TEST_ROOM_ID),
                RedisSeatKeys.bookedKey(OTHER_ROOM_ID), RedisSeatKeys.holdKey(OTHER_ROOM_ID),
                "ktv:booking:lock:" + TEST_ROOM_ID));
    }

    @Test
    @DisplayName("22 条 DB 数据重建：差异 0、幂等、锁 key 不被误删")
    void rebuildIsExactIdempotentAndKeepsLockKeys() {
        LocalDateTime now = LocalDateTime.now();
        // 与 DB DATETIME(0) 精度对齐（秒级），避免毫秒差导致期望 member 对不上
        LocalDateTime expiresFuture = now.plusMinutes(15).withNano(0);
        LocalDateTime expiresPast = now.minusMinutes(1).withNano(0);

        // ---------- 测试包厢：10 条，其中有效 6 条 ----------
        long c1 = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(8, 0), tomorrow.atTime(10, 0), null);
        long c2 = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(10, 0), tomorrow.atTime(12, 0), null);
        insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "IN_USE",
                tomorrow.atTime(12, 0), tomorrow.atTime(14, 0), null);
        insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "COMPLETED",
                tomorrow.atTime(14, 0), tomorrow.atTime(16, 0), null);
        long pendingFuture = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "PENDING_PAYMENT",
                tomorrow.atTime(16, 0), tomorrow.atTime(18, 0), expiresFuture);
        // 已过期 pending：不占位
        insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "PENDING_PAYMENT",
                tomorrow.atTime(18, 0), tomorrow.atTime(20, 0), expiresPast);
        // 已取消 / 已过期：不占位
        insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "CANCELLED",
                tomorrow.atTime(20, 0), tomorrow.atTime(22, 0), null);
        insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "EXPIRED",
                tomorrow.atTime(22, 0), tomorrow.atTime(23, 0), null);
        // 逻辑删除：不占位
        long deleted = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(6, 0), tomorrow.atTime(7, 0), null);
        jdbc.update("UPDATE booking SET deleted = 1 WHERE id = ?", deleted);
        // 未过期 pending：占位
        long pendingFuture2 = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "PENDING_PAYMENT",
                tomorrow.atTime(5, 0), tomorrow.atTime(6, 0), expiresFuture);

        // ---------- 另一包厢：12 条，其中有效 8 条 ----------
        long o1 = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(4, 0), tomorrow.atTime(5, 0), null);
        long o2 = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(6, 0), tomorrow.atTime(7, 0), null);
        long o3 = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(7, 0), tomorrow.atTime(8, 0), null);
        long o4 = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(8, 0), tomorrow.atTime(10, 0), null);
        long o5 = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(10, 0), tomorrow.atTime(12, 0), null);
        insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "IN_USE",
                tomorrow.atTime(12, 0), tomorrow.atTime(14, 0), null);
        insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "COMPLETED",
                tomorrow.atTime(14, 0), tomorrow.atTime(16, 0), null);
        insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "PENDING_PAYMENT",
                tomorrow.atTime(16, 0), tomorrow.atTime(18, 0), expiresFuture);
        insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "PENDING_PAYMENT",
                tomorrow.atTime(18, 0), tomorrow.atTime(20, 0), expiresPast);
        insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CANCELLED",
                tomorrow.atTime(20, 0), tomorrow.atTime(22, 0), null);
        insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "EXPIRED",
                tomorrow.atTime(22, 0), tomorrow.atTime(23, 0), null);
        long deletedOther = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrow.atTime(2, 0), tomorrow.atTime(3, 0), null);
        jdbc.update("UPDATE booking SET deleted = 1 WHERE id = ?", deletedOther);

        // 放一个锁 key，重建器只能清 ktv:booking:booked:*，不能误删它
        String lockKey = "ktv:booking:lock:" + TEST_ROOM_ID;
        redisTemplate.opsForValue().set(lockKey, "1");

        // ---------- 第一次重建 ----------
        RebuildResult first = rebuildService.rebuild();
        assertEquals(14, first.dbRows(), "DB 有效占用应为 14 条（6 + 8）");
        assertEquals(14, first.written());
        assertEquals(2, first.rooms());
        assertEquals(0, first.divergence(), "重建后 Redis 与 DB 差异必须为 0");

        Set<String> testRoomSeats = syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID));
        assertEquals(6, testRoomSeats.size());
        assertTrue(testRoomSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(10, 0)), c1, 0L)));
        assertTrue(testRoomSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(12, 0)), c2, 0L)));
        assertTrue(testRoomSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(18, 0)),
                pendingFuture, SeatTimeUtil.toMillis(expiresFuture))));
        assertTrue(testRoomSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(6, 0)),
                pendingFuture2, SeatTimeUtil.toMillis(expiresFuture))));

        Set<String> otherSeats = syncService.readSeatMembers(RedisSeatKeys.bookedKey(OTHER_ROOM_ID));
        assertEquals(8, otherSeats.size());
        assertTrue(otherSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(5, 0)), o1, 0L)));
        assertTrue(otherSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(10, 0)), o4, 0L)));
        assertTrue(otherSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(12, 0)), o5, 0L)));
        assertTrue(otherSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(8, 0)), o3, 0L)));
        assertTrue(otherSeats.contains(SeatMember.bookedMember(SeatTimeUtil.toMillis(tomorrow.atTime(7, 0)), o2, 0L)));

        assertTrue(Boolean.TRUE.equals(redisTemplate.hasKey(lockKey)), "重建器不得误删锁 key");

        // ---------- 第二次重建：幂等，结果完全一致 ----------
        RebuildResult second = rebuildService.rebuild();
        assertEquals(first.dbRows(), second.dbRows());
        assertEquals(first.written(), second.written());
        assertEquals(0, second.divergence());
        assertEquals(testRoomSeats, syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID)));
        assertEquals(otherSeats, syncService.readSeatMembers(RedisSeatKeys.bookedKey(OTHER_ROOM_ID)));
        assertTrue(Boolean.TRUE.equals(redisTemplate.hasKey(lockKey)), "第二次重建也不得误删锁 key");
    }
}
