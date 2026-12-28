package com.ktv.common.web;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * AI 返回码与 HTTP 映射：50301 → 503、42901 → 429（按 code/100 段位自动解析）。
 */
@DisplayName("AI 返回码与 HTTP 映射")
class AiResultCodeMappingTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("AI_UNAVAILABLE(50301) → HTTP 503")
    void aiUnavailableMapsTo503() {
        assertEquals(50301, ResultCode.AI_UNAVAILABLE.getCode());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, GlobalExceptionHandler.httpStatusOf(ResultCode.AI_UNAVAILABLE));

        ResponseEntity<Result<Void>> response =
                handler.handleBizException(new BizException(ResultCode.AI_UNAVAILABLE));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        Result<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(50301, body.getCode());
        assertEquals("AI 服务暂不可用", body.getMessage());
    }

    @Test
    @DisplayName("RATE_LIMITED(42901) → HTTP 429")
    void rateLimitedMapsTo429() {
        assertEquals(42901, ResultCode.RATE_LIMITED.getCode());
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, GlobalExceptionHandler.httpStatusOf(ResultCode.RATE_LIMITED));

        ResponseEntity<Result<Void>> response =
                handler.handleBizException(new BizException(ResultCode.RATE_LIMITED));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
        Result<Void> body = response.getBody();
        assertNotNull(body);
        assertEquals(42901, body.getCode());
        assertEquals("请求频率超限", body.getMessage());
    }
}
