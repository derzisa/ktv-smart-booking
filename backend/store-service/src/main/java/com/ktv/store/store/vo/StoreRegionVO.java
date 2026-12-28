package com.ktv.store.store.vo;

import lombok.Getter;
import lombok.Setter;

/** 门店省/市/区县去重项（GET /api/stores/regions；不单独建区域表） */
@Getter
@Setter
public class StoreRegionVO {
    private String province;
    private String city;
    private String district;
}
