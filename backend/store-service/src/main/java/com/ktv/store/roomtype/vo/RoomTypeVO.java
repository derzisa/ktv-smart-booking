package com.ktv.store.roomtype.vo;

import lombok.Getter;
import lombok.Setter;

/** 包厢类型出参（按 openapi v1.1；全局数据，storeId 固定返回 null） */
@Getter
@Setter
public class RoomTypeVO {

    private Long id;
    private Long storeId;   // 恒为 null
    private String name;
    private Integer minCapacity;
    private Integer maxCapacity;
}