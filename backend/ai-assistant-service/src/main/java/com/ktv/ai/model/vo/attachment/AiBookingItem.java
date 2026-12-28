package com.ktv.ai.model.vo.attachment;

import com.ktv.ai.util.LongAmountSerializer;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;

/** 附件 BOOKINGS 的预约项（openapi v4.4.0 AiBookingItem）：bookingId 字符串、payableAmount 整数分、时间 +08:00。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiBookingItem {

    private Long bookingId;
    private String bookingNo;
    private String storeName;
    private String roomName;
    private String roomTypeName;
    private String setMealName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String bookingStatus;
    private String paymentStatus;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long payableAmount;

    private LocalDateTime expiresAt;
}
