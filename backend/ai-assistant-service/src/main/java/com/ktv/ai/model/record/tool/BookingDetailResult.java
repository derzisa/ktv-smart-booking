package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiBookingItem;
import com.ktv.ai.model.vo.attachment.AiBookingsAttachment;

import java.util.List;

/**
 * getBookingDetail 返回：当前顾客本人预约精简信息（单条或按 status/limit 分页，limit 默认 5 最大 10）；
 * total 为满足条件的总数；error 非空表示查询失败。
 */
public record BookingDetailResult(List<BookingItem> bookings, Integer total, AiToolError error) {

    public static BookingDetailResult failed(AiToolError error) {
        return new BookingDetailResult(List.of(), 0, error);
    }

    public AiBookingsAttachment toAttachment() {
        if (error != null) {
            return null;
        }
        List<AiBookingItem> items = bookings == null ? List.of()
                : bookings.stream().map(BookingItem::toAttachmentItem).toList();
        return AiBookingsAttachment.of(total, items);
    }
}
