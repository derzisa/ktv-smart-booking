package com.ktv.transaction.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 订单表（V4）；phase 1 一会一单，支付状态与预约状态分离。 */
@Getter
@Setter
@TableName("orders")
public class OrderDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String orderNo;
    private Long bookingId;
    private Long customerId;
    private Long totalAmount;
    private Long payableAmount;
    private Long paidAmount;
    private String paymentStatus;
    private String paymentChannel;
    private LocalDateTime expiresAt;
    private LocalDateTime paidAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}