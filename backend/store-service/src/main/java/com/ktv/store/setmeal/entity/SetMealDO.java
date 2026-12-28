package com.ktv.store.setmeal.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 套餐表实体（对应 set_meal 表）；价格整数分。 */
@Getter
@Setter
@TableName("set_meal")
public class SetMealDO {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String name;
    private Integer durationMinutes;
    private Long price;         // 整数分；VO 字段名 priceAmount
    private String status;      // ON_SALE / OFF_SALE
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}