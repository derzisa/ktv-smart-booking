package com.ktv.transaction.booking.seat;

import com.ktv.common.constant.BookingConstant;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 生产版座位冲突判定：用 {@link StringRedisTemplate} + {@link DefaultRedisScript} 执行 resources/lua/*.lua。
 *
 * <p>为什么用 StringRedisTemplate：座位表 key 的 member 是纯文本协议（{@code endMs|id|expiresAtMs}），
 * 用字符串序列化最直观，也避免 JDK 序列化把 Redis 数据写成二进制、重建器/Lua 无法解析。
 *
 * <p>异常策略：Redis 连接失败/脚本执行异常直接向上抛，由 {@link LuaSeatStrategy}
 * 统一 catch 后记录 WARN 并回退 DB 路径（seatPath=db-fallback）；本类不吞异常。
 */
@Component
public class LuaSeatOps implements SeatOps {

    /** 清洁缓冲：与 queryConflictCount 的 INTERVAL 3 MINUTE 对齐，直接复用业务常量 */
    public static final long CLEANING_BUFFER_MS = BookingConstant.CLEANING_MINUTES * 60_000L;

    private final StringRedisTemplate redisTemplate;
    private final DefaultRedisScript<Long> holdScript;
    private final DefaultRedisScript<Long> releaseHoldScript;
    private final DefaultRedisScript<Long> confirmHoldScript;

    public LuaSeatOps(
            StringRedisTemplate redisTemplate,
            @Qualifier("seatHoldScript") DefaultRedisScript<Long> holdScript,
            @Qualifier("seatReleaseHoldScript") DefaultRedisScript<Long> releaseHoldScript,
            @Qualifier("seatConfirmHoldScript") DefaultRedisScript<Long> confirmHoldScript) {
        this.redisTemplate = redisTemplate;
        this.holdScript = holdScript;
        this.releaseHoldScript = releaseHoldScript;
        this.confirmHoldScript = confirmHoldScript;
    }

    @Override
    public boolean checkAndHold(Long roomId, long startMs, long endMs, long nowMs, String holdId, long holdTtlMs) {
        // 原子脚本：KEYS[1] 正式占位表、KEYS[2] hold 表；1=占位成功，0=冲突
        Long result = redisTemplate.execute(holdScript,
                List.of(RedisSeatKeys.bookedKey(roomId), RedisSeatKeys.holdKey(roomId)),
                String.valueOf(startMs), String.valueOf(endMs), String.valueOf(nowMs),
                String.valueOf(CLEANING_BUFFER_MS), holdId, String.valueOf(holdTtlMs));
        return Long.valueOf(1L).equals(result);
    }

    @Override
    public void releaseHold(Long roomId, long startMs, String holdId) {
        redisTemplate.execute(releaseHoldScript,
                List.of(RedisSeatKeys.holdKey(roomId)),
                String.valueOf(startMs), holdId);
    }

    @Override
    public boolean confirmHold(Long roomId, long startMs, long endMs, String holdId, Long bookingId, long expiresAtMs) {
        Long result = redisTemplate.execute(confirmHoldScript,
                List.of(RedisSeatKeys.bookedKey(roomId), RedisSeatKeys.holdKey(roomId)),
                String.valueOf(startMs), String.valueOf(endMs), holdId,
                String.valueOf(bookingId), String.valueOf(expiresAtMs));
        return Long.valueOf(1L).equals(result);
    }
}
