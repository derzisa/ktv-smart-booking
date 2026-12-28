package com.ktv.user.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** 总部创建员工入参；role=2 时 storeId 必填（Service 校验）。 */
@Getter
@Setter
public class StaffSaveDTO {

    @NotBlank(message = "手机号不能为空")
    private String phone;

    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 32, message = "密码长度需在 6-32 位之间")
    private String password;

    @NotBlank(message = "姓名不能为空")
    private String name;

    @NotNull(message = "角色不能为空")
    @Min(value = 1, message = "角色只能是 1 总部 / 2 门店")
    @Max(value = 2, message = "角色只能是 1 总部 / 2 门店")
    private Integer role;

    /** 仅 role=2 使用 */
    private Long storeId;
}
