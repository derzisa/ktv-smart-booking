package com.ktv.transaction.booking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 预约主表（V4）；门店/包厢/类型/套餐名称与价格均为历史快照。 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("booking")
public class BookingDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String bookingNo;
    private Long customerId;
    private Long storeId;
    private String storeName;
    private Long roomId;
    private String roomName;
    private Long roomTypeId;
    private String roomTypeName;
    private Long setMealId;
    private String setMealName;
    private Long packagePrice;
    private Integer durationMinutes;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String bookingStatus;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}