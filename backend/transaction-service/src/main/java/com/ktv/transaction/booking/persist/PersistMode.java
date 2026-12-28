package com.ktv.transaction.booking.persist;

import lombok.extern.slf4j.Slf4j;

/**
 * V4 落库模式：只表达 {@code booking.persist.mode} 的配置选择（{@code sync|async}）。
 *
 * <p>非法/空配置按最保守的 {@link #SYNC} 处理并打 WARN（默认同步落库，行为与 V3 完全一致）。
 */
@Slf4j
public enum PersistMode {

    /** 默认：同步落库，行为与 V3 完全一致（回滚开关） */
    SYNC("sync"),

    /** MQ 异步落库（仅 mode=async 且 booking.persist.mq.enabled=true 才生效） */
    ASYNC("async");

    private final String value;

    PersistMode(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static PersistMode parse(String raw) {
        if (raw != null) {
            String value = raw.trim();
            for (PersistMode candidate : values()) {
                if (candidate.value.equalsIgnoreCase(value)) {
                    return candidate;
                }
            }
            log.warn("booking.persist.mode={} 不是 sync|async，按 sync 处理", raw);
        }
        return SYNC;
    }
}
