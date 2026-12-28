package com.ktv.store.store.dto;

import lombok.Getter;
import lombok.Setter;

/** 门店查询入参（分页 + 筛选） */
@Getter
@Setter
public class StoreQueryDTO {
    private Integer page = 1;
    private Integer size = 10;
    private String province; // 省份精确筛选
    private String city;     // 城市模糊筛选
    private String district; // 区县精确筛选
    private String name;     // 门店名模糊筛选（管理端）
    private String address;  // 地址模糊筛选（管理端，含区县）
    private String status;   // OPEN / CLOSED
    private String keyword;  // 城市/名称/地址模糊匹配（OR，整组与其他条件 AND）
}