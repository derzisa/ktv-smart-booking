package com.ktv.transaction.booking.seat;

import com.ktv.transaction.booking.record.SeatMember;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V3 生产 Lua 判定测试（真实 Redis）：3 分钟缓冲边界、PENDING 过期、hold 原子互斥、
 * hold 过期清理、释放、转正。口径与 queryConflictCount 对齐。
 */
@DisplayName("Redis Lua 座位判定")
class LuaSeatOpsTest extends AbstractTransactionDbTest {

    private static final long MIN = 60_000L;
    private static final long HOUR = 60 * MIN;
    /** 固定基准时间（毫秒），只用相对大小，避免时区影响 */
    private static final long T0 = 1_800_000_000_000L;

    @Autowired
    private SeatOps ops;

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
    @DisplayName("3 分钟缓冲边界与 SQL 严格不等号一致")
    void bufferBoundariesMatchSql() {
        long now = System.currentTimeMillis();
        syncService.addSeat(TEST_ROOM_ID, T0, T0 + 2 * HOUR, 1L, 0L);

        // 完全重叠 → 冲突（占位失败）
        assertFalse(ops.checkAndHold(TEST_ROOM_ID, T0, T0 + 2 * HOUR, now, "hb0", 30_000L));
        // 新单开始 = 旧单结束 + 3 分钟：旧 end == newStart - 3min，严格大于不成立 → 不冲突（可占位）
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 2 * HOUR + 3 * MIN, T0 + 4 * HOUR, now, "hb1", 30_000L));
        ops.releaseHold(TEST_ROOM_ID, T0 + 2 * HOUR + 3 * MIN, "hb1");
        // 新单开始 = 旧单结束 + 2 分钟：落在缓冲内 → 冲突
        assertFalse(ops.checkAndHold(TEST_ROOM_ID, T0 + 2 * HOUR + 2 * MIN, T0 + 4 * HOUR, now, "hb2", 30_000L));
        // 新单结束 = 旧单开始 - 3 分钟：旧 start == newEnd + 3min，严格小于不成立 → 不冲突
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 - 3 * HOUR, T0 - 3 * MIN, now, "hb3", 30_000L));
        ops.releaseHold(TEST_ROOM_ID, T0 - 3 * HOUR, "hb3");
        // 新单结束 = 旧单开始 - 3 分钟 + 1ms：落在缓冲内 → 冲突
        assertFalse(ops.checkAndHold(TEST_ROOM_ID, T0 - 3 * HOUR, T0 - 3 * MIN + 1, now, "hb4", 30_000L));
    }

    @Test
    @DisplayName("PENDING_PAYMENT 过期后不再占位，未过期仍占位")
    void expiredPendingDoesNotBlock() {
        long now = System.currentTimeMillis();
        // 已过期 pending：expiresAtMs <= nowMs → 不挡位（可以占位）
        syncService.addSeat(TEST_ROOM_ID, T0 + 5 * HOUR, T0 + 7 * HOUR, 2L, now - 1000L);
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 5 * HOUR, T0 + 7 * HOUR, now, "he1", 30_000L));
        ops.releaseHold(TEST_ROOM_ID, T0 + 5 * HOUR, "he1");
        // 未过期 pending：仍占位（占位失败）
        syncService.addSeat(TEST_ROOM_ID, T0 + 8 * HOUR, T0 + 10 * HOUR, 3L, now + 60_000L);
        assertFalse(ops.checkAndHold(TEST_ROOM_ID, T0 + 8 * HOUR, T0 + 10 * HOUR, now, "he2", 30_000L));
    }

    @Test
    @DisplayName("hold 原子互斥、释放后可再占、过期 hold 自动失效")
    void holdLifecycle() {
        long now = System.currentTimeMillis();
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 20 * HOUR, T0 + 22 * HOUR, now, "h1", 30_000L));
        // 同区间第二个请求拿不到 hold
        assertFalse(ops.checkAndHold(TEST_ROOM_ID, T0 + 20 * HOUR, T0 + 22 * HOUR, now, "h2", 30_000L));
        // 相邻且满足 3 分钟缓冲的另一个区间可以占
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 22 * HOUR + 3 * MIN, T0 + 24 * HOUR, now, "h3", 30_000L));

        // 释放 h1 后可重新占
        ops.releaseHold(TEST_ROOM_ID, T0 + 20 * HOUR, "h1");
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 20 * HOUR, T0 + 22 * HOUR, now, "h4", 30_000L));

        // 极短 TTL 的 hold 过期后自动失效，不永久挡位
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 30 * HOUR, T0 + 32 * HOUR, now, "h5", 1L));
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 30 * HOUR, T0 + 32 * HOUR, now + 10L, "h6", 30_000L));
    }

    @Test
    @DisplayName("confirmHold：删 hold + 写正式占位原子完成，且幂等")
    void confirmHoldConvertsToSeat() {
        long now = System.currentTimeMillis();
        assertTrue(ops.checkAndHold(TEST_ROOM_ID, T0 + 40 * HOUR, T0 + 42 * HOUR, now, "h7", 30_000L));

        assertTrue(ops.confirmHold(TEST_ROOM_ID, T0 + 40 * HOUR, T0 + 42 * HOUR, "h7", 77L, 0L));

        Set<String> seats = syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID));
        assertEquals(Set.of(SeatMember.bookedMember(T0 + 42 * HOUR, 77L, 0L)), seats);
        Set<String> holds = redisTemplate.opsForZSet().range(RedisSeatKeys.holdKey(TEST_ROOM_ID), 0, -1);
        assertTrue(holds == null || holds.isEmpty(), "转正后 hold 必须被删除");
        // 正式占位已写入：同区间再次占位必须冲突
        assertFalse(ops.checkAndHold(TEST_ROOM_ID, T0 + 40 * HOUR, T0 + 42 * HOUR, now, "h8", 30_000L));

        // 幂等：hold 已不存在时再次 confirm，仍返回成功且不重复写入
        assertTrue(ops.confirmHold(TEST_ROOM_ID, T0 + 40 * HOUR, T0 + 42 * HOUR, "h7", 77L, 0L));
        assertEquals(1, syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID)).size());
    }
}
