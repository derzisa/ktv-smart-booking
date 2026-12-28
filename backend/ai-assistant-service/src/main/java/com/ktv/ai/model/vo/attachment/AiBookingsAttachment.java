package com.ktv.ai.model.vo.attachment;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 附件 BOOKINGS（openapi v4.4.0 AiBookingsAttachment）：getBookingDetail 本人预约摘要列表。 */
@Getter
@Setter
public class AiBookingsAttachment extends AiAttachment {

    public static final String TYPE = "BOOKINGS";

    private Integer total;
    private List<AiBookingItem> bookings;

    public AiBookingsAttachment() {
        super(TYPE);
    }

    public AiBookingsAttachment(String type, Integer total, List<AiBookingItem> bookings) {
        super(type);
        this.total = total;
        this.bookings = bookings == null ? List.of() : bookings;
    }

    public static AiBookingsAttachment of(Integer total, List<AiBookingItem> bookings) {
        return new AiBookingsAttachment(TYPE, total, bookings);
    }
}
