package com.ktv.store.room.dto;

import lombok.Getter;
import lombok.Setter;

/** 包厢查询入参（分页 + 筛选） */
@Getter
@Setter
public class RoomQueryDTO {

    private Integer page = 1;
    private Integer size = 10;
    private Long storeId;
    private Long roomTypeId;
    private String status;      // ENABLED / DISABLED / MAINTENANCE
    private Integer capacityMin; // 按包厢类型 max_capacity >= capacityMin 过滤
}