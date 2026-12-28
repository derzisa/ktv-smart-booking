package com.ktv.store.setmeal.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 套餐新增入参；roomTypeIds 为套餐适用的包厢类型（至少一个）。 */
@Getter
@Setter
public class SetMealSaveDTO {

    @NotBlank(message = "套餐名不能为空")
    @Size(max = 64, message = "套餐名不能超过64个字符")
    private String name;

    @NotNull(message = "套餐时长不能为空")
    @Min(value = 1, message = "套餐时长至少为1分钟")
    private Integer durationMinutes;

    @NotNull(message = "套餐价格不能为空")
    @Min(value = 0, message = "套餐价格不能为负")
    private Long priceAmount;

    @NotBlank(message = "套餐状态不能为空")
    @Pattern(regexp = "ON_SALE|OFF_SALE", message = "套餐状态只能是 ON_SALE/OFF_SALE")
    private String status;

    @NotEmpty(message = "套餐至少要关联一个包厢类型")
    private List<Long> roomTypeIds;
}