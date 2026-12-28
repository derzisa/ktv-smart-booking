package com.ktv.store.setmeal.dto;

import lombok.Getter;
import lombok.Setter;

/** 套餐查询入参（按契约返回数组，不分页；name/status 筛选） */
@Getter
@Setter
public class SetMealQueryDTO {

    private String name;
    private String status;      // ON_SALE / OFF_SALE
}