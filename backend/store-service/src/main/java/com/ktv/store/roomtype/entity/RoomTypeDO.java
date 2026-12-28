package com.ktv.store.roomtype.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 包厢类型表实体（对应 room_type 表）；全局数据，不挂门店。 */
@Getter
@Setter
@TableName("room_type")
public class RoomTypeDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String name;
    private Integer minCapacity;
    private Integer maxCapacity;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}