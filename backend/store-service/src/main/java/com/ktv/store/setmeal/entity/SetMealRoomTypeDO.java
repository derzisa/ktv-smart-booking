package com.ktv.store.setmeal.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 套餐↔包厢类型 映射表（复合主键，无 id / 无 deleted）。
 * 该表物理删：映射关系重加会撞唯一键（见 V1 DDL 注释）。
 */
@Getter
@Setter
@TableName("set_meal_room_type")
public class SetMealRoomTypeDO {

    private Long setMealId;
    private Long roomTypeId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}