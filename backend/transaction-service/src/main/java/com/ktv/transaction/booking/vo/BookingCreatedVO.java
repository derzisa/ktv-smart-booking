package com.ktv.transaction.booking.vo;

import com.ktv.transaction.util.LongAmountSerializer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;

/** 创建预约成功响应（openapi v2.0 BookingCreatedVO）。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingCreatedVO {

    private Long bookingId;
    private String bookingNo;
    private Long orderId;
    private String orderNo;
    private String bookingStatus;
    private String paymentStatus;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime expiresAt;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long payableAmount;
}