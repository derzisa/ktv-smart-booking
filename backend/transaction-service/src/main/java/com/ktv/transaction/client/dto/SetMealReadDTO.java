package com.ktv.transaction.client.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** store-service 套餐读取模型；priceAmount 为整数分。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SetMealReadDTO {

    private Long id;
    private String name;
    private Long priceAmount;
    private Integer durationMinutes;
    private String status;
    private List<Long> roomTypeIds;
}
