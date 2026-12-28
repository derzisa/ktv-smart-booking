package com.ktv.transaction.booking.record;

import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

/**
 * 超时关单延迟消息体。
 *
 * <p>线上 JSON 固定为 {@code {"bookingId":"<字符串Long>","roomId":"<字符串Long>"}}：
 * ID 用字符串避免跨端数字精度问题；反序列化时 Jackson 会自动把字符串转回 Long。
 */
public record TimeoutMessage(
        @JsonSerialize(using = ToStringSerializer.class) Long bookingId,
        @JsonSerialize(using = ToStringSerializer.class) Long roomId) {
}
