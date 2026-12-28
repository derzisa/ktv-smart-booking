package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiRoomItem;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import static com.ktv.common.constant.BookingConstant.ROOM_ENABLED;

/** queryAvailableRooms 返回的包厢项（工具 JSON schema 依赖组件名/顺序/注解）。 */
public record AvailableRoomItem(
        @JsonSerialize(using = ToStringSerializer.class) Long roomId,
        String roomName,
        @JsonSerialize(using = ToStringSerializer.class) Long roomTypeId,
        String roomTypeName,
        Integer minCapacity,
        Integer maxCapacity,
        boolean available,
        String reason) {

    public AiRoomItem toAttachmentItem() {
        return new AiRoomItem(roomId, roomName, roomTypeId, roomTypeName,
                minCapacity, maxCapacity, ROOM_ENABLED, available, reason);
    }
}
