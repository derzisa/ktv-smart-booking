package com.ktv.transaction.client.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** store-service 包厢读取模型；容量字段由包厢类型 join 补全。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RoomReadDTO {

    private Long id;
    private Long storeId;
    private Long roomTypeId;
    private String name;
    private String status;
    private String roomTypeName;
    private Integer capacity;
    private Integer minCapacity;
    private Integer maxCapacity;
}
