package com.ktv.common.enums;

import lombok.Getter;

@Getter
public enum AccountType {
    STAFF("STAFF"),
    CUSTOMER("CUSTOMER");

    private final String type;

    AccountType(String type) {
        this.type = type;
    }
}
