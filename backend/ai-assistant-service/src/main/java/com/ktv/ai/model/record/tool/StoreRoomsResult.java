package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiRoomItem;
import com.ktv.ai.model.vo.attachment.AiRoomsAttachment;

import java.time.LocalTime;
import java.util.List;

/** listStoreRooms 返回：门店启用包厢列表（不需要时间/人数，available=null）；error 非空表示查询失败。 */
public record StoreRoomsResult(
        Long storeId,
        String storeName,
        LocalTime openTime,
        LocalTime closeTime,
        List<StoreRoomItem> rooms,
        AiToolError error) {

    public static StoreRoomsResult failed(AiToolError error) {
        return new StoreRoomsResult(null, null, null, null, List.of(), error);
    }

    public AiRoomsAttachment toAttachment() {
        if (error != null) {
            return null;
        }
        List<AiRoomItem> items = rooms == null ? List.of()
                : rooms.stream().map(StoreRoomItem::toAttachmentItem).toList();
        return AiRoomsAttachment.list(storeId, storeName, openTime, closeTime, items);
    }
}
