package com.ktv.store.store.vo;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalTime;

/** 门店出参（按契约 v1.1；status 来自 DO.businessStatus，映射在 service） */
@Getter
@Setter
public class StoreVO {
    private Long id;                 // 全局 Long→String，序列化为字符串
    private String name;
    private String province;
    private String city;
    private String district;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String status;           // OPEN / CLOSED
    private String contactNumber;
    private LocalTime openTime;      // 序列化默认 HH:mm:ss，前端可截取 HH:mm
    private LocalTime closeTime;
    private Integer isArchive;
}