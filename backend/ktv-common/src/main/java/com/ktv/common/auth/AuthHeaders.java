package com.ktv.common.auth;

/** 网关写入、下游只读的身份头名称。 */
public final class AuthHeaders {

    public static final String ACCOUNT_ID = "X-Account-Id";
    public static final String ACCOUNT_TYPE = "X-Account-Type";
    public static final String ROLE = "X-Role";
    public static final String STORE_ID = "X-Store-Id";

    private AuthHeaders() {
    }
}