package com.ktv.user.customer.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 顾客出参（不含密码）。 */
@Getter
@Setter
public class CustomerVO {
    private Long id;
    private String phone;
    private String nickname;
    private String avatarUrl;
    private String status;
    private LocalDateTime createdAt;
}
