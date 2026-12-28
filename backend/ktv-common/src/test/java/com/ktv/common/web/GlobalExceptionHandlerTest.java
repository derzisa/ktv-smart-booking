package com.ktv.common.web;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void bizExceptionUsesResultCodeAndRealHttpStatus() {
        ResponseEntity<Result<Void>> response =
                handler.handleBizException(new BizException(ResultCode.BOOKING_TIME_CONFLICT));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        Result<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(40901, body.getCode());
        assertEquals("预约时间区间冲突", body.getMessage());
        assertNull(body.getData());
    }

    @Test
    void bizExceptionCustomMessageIsKept() {
        ResponseEntity<Result<Void>> response =
                handler.handleBizException(new BizException(ResultCode.NOT_FOUND, "门店不存在"));

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(40401, response.getBody().getCode());
        assertEquals("门店不存在", response.getBody().getMessage());
    }

    @Test
    void unknownExceptionIs50001AndDoesNotLeakDetails() {
        ResponseEntity<Result<Void>> response =
                handler.handleException(new IllegalStateException("sql: select * from t; password=xxx"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        Result<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(50001, body.getCode());
        assertEquals("系统内部错误", body.getMessage());
        assertFalse(body.getMessage().contains("password"));
        assertFalse(body.getMessage().contains("sql"));
    }

    @Test
    void everyResultCodeMapsToHttpStatusBySegment() {
        assertEquals(HttpStatus.BAD_REQUEST, GlobalExceptionHandler.httpStatusOf(ResultCode.PARAM_ERROR));
        assertEquals(HttpStatus.UNAUTHORIZED, GlobalExceptionHandler.httpStatusOf(ResultCode.UNAUTHORIZED));
        assertEquals(HttpStatus.UNAUTHORIZED, GlobalExceptionHandler.httpStatusOf(ResultCode.TOKEN_EXPIRED));
        assertEquals(HttpStatus.FORBIDDEN, GlobalExceptionHandler.httpStatusOf(ResultCode.FORBIDDEN));
        assertEquals(HttpStatus.FORBIDDEN, GlobalExceptionHandler.httpStatusOf(ResultCode.DATA_SCOPE_DENIED));
        assertEquals(HttpStatus.NOT_FOUND, GlobalExceptionHandler.httpStatusOf(ResultCode.NOT_FOUND));
        assertEquals(HttpStatus.CONFLICT, GlobalExceptionHandler.httpStatusOf(ResultCode.BOOKING_TIME_CONFLICT));
        assertEquals(HttpStatus.CONFLICT, GlobalExceptionHandler.httpStatusOf(ResultCode.STATUS_NOT_ALLOWED));
        assertEquals(HttpStatus.CONFLICT, GlobalExceptionHandler.httpStatusOf(ResultCode.DUPLICATE_SUBMIT));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, GlobalExceptionHandler.httpStatusOf(ResultCode.RATE_LIMITED));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, GlobalExceptionHandler.httpStatusOf(ResultCode.SYSTEM_ERROR));
    }
}