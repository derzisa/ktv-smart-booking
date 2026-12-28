package com.ktv.user.staff.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 员工出参（不含密码）。 */
@Getter
@Setter
public class StaffVO {
    private Long id;
    private String phone;
    private String name;
    private Integer role;
    private Long storeId;
    private String status;
    private LocalDateTime createdAt;
}
