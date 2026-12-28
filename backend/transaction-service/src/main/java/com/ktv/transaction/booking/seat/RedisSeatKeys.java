package com.ktv.transaction.booking.seat;

/**
 * V3 座位表的 Redis key 唯一事实来源（Lua 脚本、同步服务、重建器共用同一口径）。
 *
 * <p>数据模型：
 * <ul>
 *   <li>正式占位 {@code ktv:booking:booked:{roomId}}：ZSET，score=startTime 毫秒；</li>
 *   <li>临时 hold {@code ktv:booking:hold:{roomId}}：ZSET，score=startTime 毫秒。</li>
 * </ul>
 *
 * <p>为什么用 ZSET：按 score=startTime 做范围裁剪，Lua 里只需扫描
 * {@code start < newEnd + 缓冲} 的候选，不用全表遍历。
 */
public final class RedisSeatKeys {

    /** 正式占位 key 前缀；重建器只清理这个前缀，绝不碰 {@code ktv:booking:lock:*} */
    public static final String BOOKED_PREFIX = "ktv:booking:booked:";
    /** 临时 hold key 前缀 */
    public static final String HOLD_PREFIX = "ktv:booking:hold:";

    private RedisSeatKeys() {
    }

    public static String bookedKey(Long roomId) {
        return BOOKED_PREFIX + roomId;
    }

    public static String holdKey(Long roomId) {
        return HOLD_PREFIX + roomId;
    }
}
