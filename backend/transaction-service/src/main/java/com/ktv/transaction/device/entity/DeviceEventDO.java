package com.ktv.transaction.device.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 模拟开门事件（V4）；唯一约束防同一预约重复开门。 */
@Getter
@Setter
@TableName("device_event")
public class DeviceEventDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long bookingId;
    private Long roomId;
    private String eventType;
    private String eventStatus;
    private String idempotencyKey;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}