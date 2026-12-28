package com.ktv.transaction.client.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalTime;

/** store-service 门店读取模型；仅保留交易链路与 AI 只读查询需要的字段（对齐 StoreVO）。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StoreReadDTO {

    private Long id;
    private String name;
    private String city;
    private String district;
    private String address;
    private String contactNumber;
    private String status;
    private LocalTime openTime;
    private LocalTime closeTime;
}
