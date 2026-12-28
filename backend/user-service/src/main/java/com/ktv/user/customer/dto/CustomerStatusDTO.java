package com.ktv.user.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/** 顾客状态变更（禁用/解禁）。 */
@Getter
@Setter
public class CustomerStatusDTO {

    @NotBlank(message = "状态不能为空")
    @Pattern(regexp = "ACTIVE|DISABLED", message = "状态只能是 ACTIVE/DISABLED")
    private String status;
}
