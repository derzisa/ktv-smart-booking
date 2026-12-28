package com.ktv.common.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** ResultCode.fromCode：按业务码反查枚举；未知码返回 SYSTEM_ERROR。 */
@DisplayName("ResultCode.fromCode 反查")
class ResultCodeTest {

    @Test
    @DisplayName("已存在业务码可反查（0/40001/40302/40401/40901/40905/40906/40902/50301）")
    void knownCodesResolveToEnum() {
        assertEquals(ResultCode.SUCCESS, ResultCode.fromCode(0));
        assertEquals(ResultCode.PARAM_ERROR, ResultCode.fromCode(40001));
        assertEquals(ResultCode.UNAUTHORIZED, ResultCode.fromCode(40101));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, ResultCode.fromCode(40302));
        assertEquals(ResultCode.NOT_FOUND, ResultCode.fromCode(40401));
        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ResultCode.fromCode(40901));
        assertEquals(ResultCode.STATUS_NOT_ALLOWED, ResultCode.fromCode(40902));
        assertEquals(ResultCode.DUPLICATE_SUBMIT, ResultCode.fromCode(40903));
        assertEquals(ResultCode.STORE_NOT_OPEN, ResultCode.fromCode(40905));
        assertEquals(ResultCode.BOOKING_START_IN_PAST, ResultCode.fromCode(40906));
        assertEquals(ResultCode.AI_UNAVAILABLE, ResultCode.fromCode(50301));
    }

    @Test
    @DisplayName("未知业务码返回 SYSTEM_ERROR")
    void unknownCodeFallsBackToSystemError() {
        assertEquals(ResultCode.SYSTEM_ERROR, ResultCode.fromCode(99999));
        assertEquals(ResultCode.SYSTEM_ERROR, ResultCode.fromCode(-1));
    }
}
