package com.ktv.transaction.booking.record;

import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

/** 创建状态值：status=PENDING/FAILED，customerId 用字符串 Long 防精度丢失。 */
public record ReservationStatus(
        String status,
        @JsonSerialize(using = ToStringSerializer.class) Long customerId,
        Integer code,
        String message) {
}
