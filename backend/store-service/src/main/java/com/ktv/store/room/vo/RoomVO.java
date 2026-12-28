package com.ktv.store.room.vo;

import lombok.Getter;
import lombok.Setter;

/**
 * 包厢出参（按 openapi v1.1）：capacity/minCapacity/maxCapacity/roomTypeName 由 room_type 补全。
 */
@Getter
@Setter
public class RoomVO {

    private Long id;
    private Long storeId;
    private Long roomTypeId;
    private String name;
    private Integer capacity;       // = room_type.max_capacity
    private String status;
    private String roomTypeName;
    private Integer minCapacity;
    private Integer maxCapacity;
}