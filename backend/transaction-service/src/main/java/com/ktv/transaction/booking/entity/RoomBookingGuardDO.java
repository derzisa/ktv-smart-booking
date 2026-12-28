package com.ktv.transaction.booking.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 包厢占用行锁（V4）；room_id 是外部稳定主键，不能用雪花重新生成。 */
@Getter
@Setter
@TableName("room_booking_guard")
public class RoomBookingGuardDO {

    @TableId(value = "room_id", type = IdType.INPUT)
    private Long roomId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}