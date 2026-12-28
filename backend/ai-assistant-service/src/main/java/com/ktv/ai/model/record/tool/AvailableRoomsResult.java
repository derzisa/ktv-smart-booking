package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiRoomItem;
import com.ktv.ai.model.vo.attachment.AiRoomsAttachment;

import java.time.LocalDateTime;
import java.util.List;

/** queryAvailableRooms 返回：门店 + 时段 + 包厢可约判断（可约优先、最多 10 条）；error 非空表示查询失败。 */
public record AvailableRoomsResult(
        String storeName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        int durationMinutes,
        int totalRooms,
        int availableCount,
        List<AvailableRoomItem> rooms,
        AiToolError error) {

    public static AvailableRoomsResult failed(AiToolError error) {
        return new AvailableRoomsResult(null, null, null, 0, 0, 0, List.of(), error);
    }

    /** 成功时生成附件 ROOMS(mode=AVAILABILITY)；error 时返回 null（失败不写附件）。 */
    public AiRoomsAttachment toAttachment() {
        if (error != null) {
            return null;
        }
        List<AiRoomItem> items = rooms == null ? List.of()
                : rooms.stream().map(AvailableRoomItem::toAttachmentItem).toList();
        return AiRoomsAttachment.availability(storeName, startTime, endTime, durationMinutes,
                totalRooms, availableCount, items);
    }
}
