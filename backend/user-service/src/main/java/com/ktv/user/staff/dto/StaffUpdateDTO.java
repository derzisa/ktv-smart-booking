package com.ktv.user.staff.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

/** 员工局部更新（PATCH，只传要改的字段）；role 不允许修改。 */
@Getter
@Setter
public class StaffUpdateDTO {

    private String name;

    /** 仅允许修改门店员工的门店 */
    private Long storeId;

    @Pattern(regexp = "ACTIVE|DISABLED", message = "状态只能是 ACTIVE/DISABLED")
    private String status;
}
