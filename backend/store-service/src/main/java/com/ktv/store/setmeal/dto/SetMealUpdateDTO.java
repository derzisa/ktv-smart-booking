package com.ktv.store.setmeal.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 套餐局部更新入参（PATCH）。
 * roomTypeIds 为 null 表示不动关联；非 null 表示整体替换（不允许空列表）。
 */
@Getter
@Setter
public class SetMealUpdateDTO {

    @Size(max = 64, message = "套餐名不能超过64个字符")
    private String name;

    @Min(value = 1, message = "套餐时长至少为1分钟")
    private Integer durationMinutes;

    @Min(value = 0, message = "套餐价格不能为负")
    private Long priceAmount;

    @Pattern(regexp = "ON_SALE|OFF_SALE", message = "套餐状态只能是 ON_SALE/OFF_SALE")
    private String status;

    private List<Long> roomTypeIds;
}