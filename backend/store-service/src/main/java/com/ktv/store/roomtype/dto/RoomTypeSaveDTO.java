package com.ktv.store.roomtype.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 包厢类型新增入参 */
@Getter
@Setter
public class RoomTypeSaveDTO {

    @NotBlank(message = "类型名不能为空")
    @Size(max = 32, message = "类型名不能超过32个字符")
    private String name;

    @NotNull(message = "最小人数不能为空")
    @Min(value = 1, message = "最小人数至少为1")
    private Integer minCapacity;

    @NotNull(message = "最大人数不能为空")
    @Min(value = 1, message = "最大人数至少为1")
    private Integer maxCapacity;

    @Size(max = 255, message = "备注不能超过255个字符")
    private String remark;
}