package com.ktv.transaction.booking.lock;

import lombok.extern.slf4j.Slf4j;

/**
 * 锁模式：只表达 {@code booking.lock.mode} 的配置选择，不表达运行时实际路径。
 * 日志必须用 {@link #logValue()}，不能打 {@link #name()}。
 */
@Slf4j
public enum LockMode {

    /** 默认：不启用 Redisson，直接走 MySQL Guard */
    GUARD("guard"),

    /** 先抢 Redisson 按房锁，再进 Guard 事务 */
    REDISSON("redisson");

    private final String logValue;

    LockMode(String logValue) {
        this.logValue = logValue;
    }

    /** 写进 {@code lockMode=} 日志字段的稳定值。 */
    public String logValue() {
        return logValue;
    }

    /** 解析配置值：非法开关值按最保守的 guard 处理，不因为配置拼错把 Redis 拉进主链路。 */
    public static LockMode normalize(String raw) {
        if (REDISSON.logValue.equalsIgnoreCase(raw)) {
            return REDISSON;
        }
        if (!GUARD.logValue.equalsIgnoreCase(raw)) {
            log.warn("booking.lock.mode={} 不是 guard|redisson，按 guard 处理", raw);
        }
        return GUARD;
    }
}
