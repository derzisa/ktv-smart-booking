package com.ktv.transaction.booking.lock;

/**
 * 一次预约创建实际走的锁路径。日志里必须打 {@link #logValue()}，不能打 {@link #name()}，
 * 否则 {@code FAIL_OPEN} 会打成大写枚举名，日志口径回归。
 */
public enum LockPath {

    /** guard 模式：不碰 Redis，空操作放行 */
    GUARD("guard"),

    /** redisson 模式：拿到了 Redis 按房锁 */
    REDISSON("redisson"),

    /** Redis 不可用/异常/中断：fail-open 回 MySQL Guard */
    FAIL_OPEN("redisson-fail-open");

    private final String logValue;

    LockPath(String logValue) {
        this.logValue = logValue;
    }

    /** 写进 {@code lockPath=} 日志字段的稳定值。 */
    public String logValue() {
        return logValue;
    }
}
