package com.ktv.store.setmeal.vo;

import com.ktv.store.support.LongAmountSerializer;
import lombok.Getter;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.util.List;

/**
 * 套餐出参（openapi v1.1 字段 + 管理端补充）：
 * storeId 固定 null（套餐全局）；status 与 roomTypeIds 为本次非破坏性新增。
 */
@Getter
@Setter
public class SetMealVO {

    private Long id;
    private Long storeId;       // 恒为 null
    private String name;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long priceAmount;   // 整数分（DO.price）；数字输出，不走 ID 的 Long→String
    private Integer durationMinutes;
    private String status;      // ON_SALE / OFF_SALE
    private List<Long> roomTypeIds;
}