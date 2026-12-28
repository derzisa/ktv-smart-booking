package com.ktv.transaction.booking.seat;

import com.ktv.transaction.booking.record.SeatMember;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 座位表 Redis 读写封装：只负责"搬运"（ZSET 增/删/改/查询/扫描），不做冲突判定。
 *
 * <p>冲突判定在 Lua（{@link LuaSeatOps}）或 DB（Guard + 冲突 SQL），
 * 本类的方法被调用方在 DB 结果确定后用来同步座位表；Redis 异常向上抛，由调用方兜底记录。
 */
@Service
public class RedisSeatDao {

    private final StringRedisTemplate redisTemplate;

    public RedisSeatDao(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 写入正式占位（ZADD，score=startMs）。
     * 同 member 重复写入是幂等的，重建/重试都安全。
     */
    public void addSeat(Long roomId, long startMs, long endMs, Long bookingId, long expiresAtMs) {
        redisTemplate.opsForZSet().add(RedisSeatKeys.bookedKey(roomId),
                SeatMember.bookedMember(endMs, bookingId, expiresAtMs), startMs);
    }

    /**
     * 按 bookingId 移除正式占位（取消/超时关单后调用）。
     * 为什么按 bookingId 扫描而不是直接拼 member：调度侧只拿得到 bookingId，不知道 endMs。
     * 单房座位数很少，range 全量读取即可，避免额外维护一份映射。
     */
    public void removeSeat(Long roomId, Long bookingId) {
        String key = RedisSeatKeys.bookedKey(roomId);
        Set<String> members = redisTemplate.opsForZSet().range(key, 0, -1);
        if (members == null || members.isEmpty()) {
            return;
        }
        String targetId = String.valueOf(bookingId);
        for (String member : members) {
            SeatMember parsed = SeatMember.parse(member);
            if (parsed != null && targetId.equals(parsed.id())) {
                redisTemplate.opsForZSet().remove(key, member);
            }
        }
    }

    /**
     * 刷新某条正式占位的 expiresAtMs（支付成功后 PENDING_PAYMENT → CONFIRMED 调用，传 0）。
     * 保留原 score(startMs) 与 endMs，只改 member 第三段，避免 Lua 把已确认订单当成过期 pending 跳过。
     */
    public void updateSeatExpiresAt(Long roomId, Long bookingId, long newExpiresAtMs) {
        String key = RedisSeatKeys.bookedKey(roomId);
        Set<ZSetOperations.TypedTuple<String>> tuples = redisTemplate.opsForZSet().rangeWithScores(key, 0, -1);
        if (tuples == null || tuples.isEmpty()) {
            return;
        }
        String targetId = String.valueOf(bookingId);
        for (ZSetOperations.TypedTuple<String> tuple : tuples) {
            String member = tuple.getValue();
            SeatMember parsed = SeatMember.parse(member);
            if (parsed == null || !targetId.equals(parsed.id())) {
                continue;
            }
            double score = tuple.getScore() == null ? 0D : tuple.getScore();
            redisTemplate.opsForZSet().remove(key, member);
            redisTemplate.opsForZSet().add(key, SeatMember.bookedMember(parsed.endMs(), bookingId, newExpiresAtMs), score);
        }
    }

    /** 读回某间包厢的全部正式占位 member（重建差异校验/测试用）。 */
    public Set<String> readSeatMembers(String bookedKey) {
        Set<String> members = redisTemplate.opsForZSet().range(bookedKey, 0, -1);
        return members == null ? Set.of() : new LinkedHashSet<>(members);
    }

    /**
     * 用 SCAN 扫描所有座位表 key（只匹配 {@code ktv:booking:booked:*}，绝不碰锁 key）。
     * 禁止 KEYS *：生产 Redis 上 KEYS 会阻塞整个实例。
     */
    public List<String> scanSeatKeys() {
        ScanOptions options = ScanOptions.scanOptions().match(RedisSeatKeys.BOOKED_PREFIX + "*").count(200).build();
        List<String> keys = new ArrayList<>();
        try (Cursor<String> cursor = redisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }
        return keys;
    }

    /** 批量删除重建前的旧座位表 key（只应传入 {@link #scanSeatKeys()} 的结果）。 */
    public void deleteKeys(Collection<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return;
        }
        redisTemplate.delete(keys);
    }
}
