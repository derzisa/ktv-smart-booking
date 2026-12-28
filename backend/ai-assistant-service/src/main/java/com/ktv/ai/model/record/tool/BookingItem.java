package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiBookingItem;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;

/** getBookingDetail 返回的本人预约精简项（工具 JSON schema 依赖组件名/顺序/注解）。 */
public record BookingItem(
        @JsonSerialize(using = ToStringSerializer.class) Long bookingId,
        String bookingNo,
        String storeName,
        String roomName,
        String roomTypeName,
        String setMealName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String bookingStatus,
        String paymentStatus,
        Long payableAmount,
        LocalDateTime expiresAt) {

    public AiBookingItem toAttachmentItem() {
        return new AiBookingItem(bookingId, bookingNo, storeName, roomName, roomTypeName, setMealName,
                startTime, endTime, bookingStatus, paymentStatus, payableAmount, expiresAt);
    }
}
