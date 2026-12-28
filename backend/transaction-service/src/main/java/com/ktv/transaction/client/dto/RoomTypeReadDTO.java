package com.ktv.transaction.client.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** store-service 包厢类型读取模型。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RoomTypeReadDTO {

    private Long id;
    private String name;
    private Integer minCapacity;
    private Integer maxCapacity;
}
