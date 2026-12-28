package com.ktv.transaction.booking.record;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ktv.transaction.booking.entity.BookingDO;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;

/**
 * V4 异步落库消息体：与同步路径组装的 {@code BookingDO} 全量业务字段快照对齐。
 *
 * <p>线上 JSON 约定：
 * <ul>
 *   <li>所有 Long 字段（ID 与金额 packagePrice）用字符串序列化，避免 JS/跨端精度问题；</li>
 *   <li>LocalDateTime 统一固定格式 {@code yyyy-MM-dd'T'HH:mm:ss}，序列化→反序列化可完整往返；</li>
 *   <li>{@code createdAt}/{@code updatedAt}/{@code deleted} 由 DB/MyBatis-Plus 默认处理，不进消息体。</li>
 * </ul>
 * {@code messageId = String.valueOf(id)}（与 reservationId 一致），由发布器写入 MQ messageId。
 */
public record PersistMessage(
        @JsonSerialize(using = ToStringSerializer.class) Long id,
        String bookingNo,
        @JsonSerialize(using = ToStringSerializer.class) Long customerId,
        @JsonSerialize(using = ToStringSerializer.class) Long storeId,
        String storeName,
        @JsonSerialize(using = ToStringSerializer.class) Long roomId,
        String roomName,
        @JsonSerialize(using = ToStringSerializer.class) Long roomTypeId,
        String roomTypeName,
        @JsonSerialize(using = ToStringSerializer.class) Long setMealId,
        String setMealName,
        @JsonSerialize(using = ToStringSerializer.class) Long packagePrice,
        Integer durationMinutes,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime startTime,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime endTime,
        String bookingStatus,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime expiresAt) {

    /** 从 API 端组装的 BookingDO 快照成消息体（字段与同步路径一致，含 expiresAt）。 */
    public static PersistMessage from(BookingDO booking) {
        return new PersistMessage(
                booking.getId(),
                booking.getBookingNo(),
                booking.getCustomerId(),
                booking.getStoreId(),
                booking.getStoreName(),
                booking.getRoomId(),
                booking.getRoomName(),
                booking.getRoomTypeId(),
                booking.getRoomTypeName(),
                booking.getSetMealId(),
                booking.getSetMealName(),
                booking.getPackagePrice(),
                booking.getDurationMinutes(),
                booking.getStartTime(),
                booking.getEndTime(),
                booking.getBookingStatus(),
                booking.getExpiresAt());
    }

    /** 还原成消费端落库用的 BookingDO（createdAt/updatedAt/deleted 由 DB/MP 默认处理）。 */
    public BookingDO toBookingDO() {
        return BookingDO.builder()
                .id(id)
                .bookingNo(bookingNo)
                .customerId(customerId)
                .storeId(storeId)
                .storeName(storeName)
                .roomId(roomId)
                .roomName(roomName)
                .roomTypeId(roomTypeId)
                .roomTypeName(roomTypeName)
                .setMealId(setMealId)
                .setMealName(setMealName)
                .packagePrice(packagePrice)
                .durationMinutes(durationMinutes)
                .startTime(startTime)
                .endTime(endTime)
                .bookingStatus(bookingStatus)
                .expiresAt(expiresAt)
                .build();
    }
}
