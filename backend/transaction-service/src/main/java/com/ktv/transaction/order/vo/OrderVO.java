package com.ktv.transaction.order.vo;

import com.ktv.transaction.util.LongAmountSerializer;
import lombok.Getter;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;

/** 订单查询响应（openapi v2.0 OrderVO）。 */
@Getter
@Setter
public class OrderVO {

    private Long orderId;
    private String orderNo;
    private Long bookingId;
    private String bookingNo;
    private Long storeId;
    private String storeName;
    private String roomName;
    private String setMealName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long totalAmount;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long payableAmount;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long paidAmount;

    private String paymentStatus;
    private String paymentChannel;
    private LocalDateTime expiresAt;
    private LocalDateTime paidAt;
    private LocalDateTime createdAt;
}