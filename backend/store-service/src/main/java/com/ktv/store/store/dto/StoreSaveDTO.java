package com.ktv.store.store.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalTime;

/**
 * 门店新增/编辑入参（id 为空=新增，非空=编辑）
 */
@Getter
@Setter
public class StoreSaveDTO {
    @NotBlank(message = "门店名不能为空")
    private String name;

    @NotBlank(message = "省不能为空")
    private String province;

    @NotBlank(message = "市不能为空")
    private String city;

    @NotBlank(message = "区不能为空")
    private String district;

    @NotBlank(message = "地址不能为空")
    private String address;

    @NotNull(message = "经度不能为空")
    private BigDecimal longitude;

    @NotNull(message = "纬度不能为空")
    private BigDecimal latitude;

    @NotBlank(message = "营业状态不能为空")
    @Pattern(regexp = "OPEN|CLOSED", message = "营业状态只能是 OPEN/CLOSED")
    private String businessStatus;

    @NotBlank(message = "联系电话不能为空")
    private String contactNumber;

    @NotNull(message = "开门时间不能为空")
    private LocalTime openTime;

    @NotNull(message = "关门时间不能为空")
    private LocalTime closeTime;

    private Integer isArchive;
}