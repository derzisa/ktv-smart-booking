package com.ktv.store.roomtype.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 包厢类型局部更新入参（PATCH：只传要改的字段） */
@Getter
@Setter
public class RoomTypeUpdateDTO {

    @Size(max = 32, message = "类型名不能超过32个字符")
    private String name;

    @Min(value = 1, message = "最小人数至少为1")
    private Integer minCapacity;

    @Min(value = 1, message = "最大人数至少为1")
    private Integer maxCapacity;

    @Size(max = 255, message = "备注不能超过255个字符")
    private String remark;
}