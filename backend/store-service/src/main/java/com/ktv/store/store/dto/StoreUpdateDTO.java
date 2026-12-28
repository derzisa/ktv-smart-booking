package com.ktv.store.store.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * 门店局部更新入参（PATCH：只传要改的字段；只校验传入值的格式，不强制必填）。
 * 不做 @NotBlank/@NotNull —— 否则变成全量必填；且 @NotBlank 不能用于 BigDecimal/LocalTime 等非字符串。
 */
@Getter
@Setter
public class StoreUpdateDTO {
    private String name;
    private String province;
    private String city;
    private String district;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;

    @Pattern(regexp = "OPEN|CLOSED", message = "营业状态只能是 OPEN/CLOSED")
    private String businessStatus;

    private String contactNumber;
    private LocalTime openTime;
    private LocalTime closeTime;
    private Integer isArchive;
}