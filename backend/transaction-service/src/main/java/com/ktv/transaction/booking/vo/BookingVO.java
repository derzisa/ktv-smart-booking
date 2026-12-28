package com.ktv.transaction.booking.vo;

import com.ktv.transaction.util.LongAmountSerializer;
import lombok.Getter;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;

/** 预约查询响应（openapi v2.1 BookingVO）。 */
@Getter
@Setter
public class BookingVO {

    private Long bookingId;
    private String bookingNo;
    private Long orderId;
    private String orderNo;
    private String paymentStatus;
    private Long customerId;
    private Long storeId;
    private String storeName;
    private Long roomId;
    private String roomName;
    private String roomTypeName;
    private Long setMealId;
    private String setMealName;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long packagePrice;

    private Integer durationMinutes;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String bookingStatus;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
}