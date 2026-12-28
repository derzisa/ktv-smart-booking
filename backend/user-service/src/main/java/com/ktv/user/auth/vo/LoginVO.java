package com.ktv.user.auth.vo;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@AllArgsConstructor
public class LoginVO {
    private String token;
    private String accountType;
    private Integer role;
    private Long storeId;
}
