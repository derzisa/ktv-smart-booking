package com.ktv.transaction.booking.seat;

import lombok.extern.slf4j.Slf4j;

/**
 * 座位判定模式：只表达 {@code booking.seat.mode} 的配置选择（当前取值 {@code db|lua}）。
 *
 * <p>日志必须用 {@link #logValue()}，不能打 {@link #name()}（枚举名大写会破坏日志口径）。
 * 非法配置值按最保守的 {@link #DB} 处理并打 WARN，不因为拼错把 Redis 拉进主链路。
 * 旧配置值 {@code sql} 继续兼容解析为 {@link #DB}（静默兼容，不报错也不打 WARN）。
 */
@Slf4j
public enum SeatJudgeMode {

    /** 默认：完全不碰座位表，DB 冲突 SQL 独立判定（回滚开关） */
    DB("db"),

    /** Lua 先裁并占位，DB 仍做最终终审 */
    LUA("lua");

    private final String logValue;

    SeatJudgeMode(String logValue) {
        this.logValue = logValue;
    }

    /** 写进 {@code seatMode=} 日志字段的稳定小写值。 */
    public String logValue() {
        return logValue;
    }

    /**
     * 解析配置值：{@code db}/{@code lua} 大小写不敏感；旧值 {@code sql} 兼容映射到 {@link #DB}；
     * 不认识的、空的都回落 {@link #DB} 并 WARN。
     */
    public static SeatJudgeMode parse(String raw) {
        if (raw != null) {
            String value = raw.trim();
            if ("sql".equalsIgnoreCase(value)) {
                return DB;
            }
            for (SeatJudgeMode candidate : values()) {
                if (candidate.logValue.equalsIgnoreCase(value)) {
                    return candidate;
                }
            }
            log.warn("booking.seat.mode={} 不是 db|lua，按 db 处理", raw);
        }
        return DB;
    }
}
