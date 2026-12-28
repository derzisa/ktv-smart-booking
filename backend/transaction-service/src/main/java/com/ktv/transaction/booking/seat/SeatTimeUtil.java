package com.ktv.transaction.booking.seat;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 座位层时间工具：把业务 LocalDateTime 统一转成毫秒时间戳，供 Lua 判定与座位表 member 使用。
 */
public final class SeatTimeUtil {

    private SeatTimeUtil() {
    }

    public static long toMillis(LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
