package com.ktv.ai.model.record.storage;

import com.fasterxml.jackson.annotation.JsonFormat;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;

/**
 * 待确认动作快照（BOOK / CANCEL 共用，未使用字段为 null）。
 * Redis 存储 JSON 依赖组件名/顺序/注解，改动须同步契约测试。
 */
public record PendingAction(
        String type,
        @JsonSerialize(using = ToStringSerializer.class) Long customerId,
        @JsonSerialize(using = ToStringSerializer.class) Long roomId,
        @JsonSerialize(using = ToStringSerializer.class) Long setMealId,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime startTime,
        Long quotedAmount,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime expiresAt,
        @JsonSerialize(using = ToStringSerializer.class) Long bookingId,
        String bookingNo) {

    public static final String TYPE_BOOK = "BOOK";
    public static final String TYPE_CANCEL = "CANCEL";

    public static PendingAction book(Long customerId, Long roomId, Long setMealId, LocalDateTime startTime,
                                     Long quotedAmount, LocalDateTime expiresAt) {
        return new PendingAction(TYPE_BOOK, customerId, roomId, setMealId, startTime,
                quotedAmount, expiresAt, null, null);
    }

    public static PendingAction cancel(Long customerId, Long bookingId, String bookingNo,
                                       LocalDateTime expiresAt) {
        return new PendingAction(TYPE_CANCEL, customerId, null, null, null, null,
                expiresAt, bookingId, bookingNo);
    }
}
