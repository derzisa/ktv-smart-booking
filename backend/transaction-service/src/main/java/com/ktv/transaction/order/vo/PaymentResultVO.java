package com.ktv.transaction.order.vo;

import com.ktv.transaction.util.LongAmountSerializer;
import com.ktv.transaction.order.entity.OrderDO;
import lombok.*;
import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;

/** 模拟支付响应（openapi v2.0 PaymentResultVO）。 */
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PaymentResultVO {

    private Long orderId;
    private String orderNo;
    private Long bookingId;
    private String paymentStatus;
    private String bookingStatus;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long paidAmount;

    private LocalDateTime paidAt;

    /** 支付结果统一组装：paymentStatus 来自订单回读，不硬编码。 */
    public static PaymentResultVO from(OrderDO order, String bookingStatus) {
        return PaymentResultVO.builder()
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .bookingId(order.getBookingId())
                .paymentStatus(order.getPaymentStatus())
                .bookingStatus(bookingStatus)
                .paidAmount(order.getPaidAmount())
                .paidAt(order.getPaidAt())
                .build();
    }
}