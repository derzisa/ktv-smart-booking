package com.ktv.user.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;

/** 员工分页筛选。 */
@Getter
@Setter
public class StaffQueryDTO {

    @Min(value = 1, message = "page 从 1 开始")
    private Integer page = 1;

    @Min(value = 1, message = "size 至少为 1")
    @Max(value = 100, message = "size 最大 100")
    private Integer size = 10;

    private Integer role;

    private Long storeId;

    /** ACTIVE / DISABLED */
    private String status;

    private String phone;
}
