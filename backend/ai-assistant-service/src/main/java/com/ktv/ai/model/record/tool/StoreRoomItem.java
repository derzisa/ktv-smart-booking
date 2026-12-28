package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiRoomItem;

/** listStoreRooms 返回的包厢项（工具 JSON schema 依赖组件名/顺序）。 */
public record StoreRoomItem(
        Long roomId,
        String roomName,
        Long roomTypeId,
        String roomTypeName,
        Integer minCapacity,
        Integer maxCapacity,
        String status) {

    public AiRoomItem toAttachmentItem() {
        return new AiRoomItem(roomId, roomName, roomTypeId, roomTypeName,
                minCapacity, maxCapacity, status, null, null);
    }
}
