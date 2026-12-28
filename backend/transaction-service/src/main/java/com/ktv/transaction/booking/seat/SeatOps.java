package com.ktv.transaction.booking.seat;

/**
 * 座位冲突判定 SPI：把"怎么判断冲突"从调用方隔离出来，便于单测用桩替换。
 *
 * <p>生产实现是 {@link LuaSeatOps}（StringRedisTemplate + Lua 原子执行）。
 * 时间入参统一为毫秒时间戳；冲突口径与 {@code queryConflictCount} 一致：
 * 生效状态 + 3 分钟清洁缓冲 + PENDING_PAYMENT 按 expires_at 判断过期。
 */
public interface SeatOps {

    /**
     * lua 模式：原子"检查 + 占位"；true=占位成功，false=冲突。
     */
    boolean checkAndHold(Long roomId, long startMs, long endMs, long nowMs, String holdId, long holdTtlMs);

    /**
     * DB 否决/异常/锁失败时撤销 hold（幂等）。
     */
    void releaseHold(Long roomId, long startMs, String holdId);

    /**
     * DB 提交成功后把 hold 转为正式占位（幂等：hold 不存在也会写入正式占位）。
     * 返回 true 表示脚本执行成功。
     */
    boolean confirmHold(Long roomId, long startMs, long endMs, String holdId, Long bookingId, long expiresAtMs);
}
