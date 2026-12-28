package com.ktv.common.web;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 全局异常处理：异常统一转 {code,message,data}，HTTP 状态真实。
 * message 只返回可给用户看的文案，不含堆栈/SQL/类名；未捕获异常打全栈但不外泄。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BizException.class)
    public ResponseEntity<Result<Void>> handleBizException(BizException ex) {
        ResultCode resultCode = ex.getResultCode();
        log.warn("业务异常: code={}, message={}", resultCode.getCode(), ex.getMessage());
        return build(httpStatusOf(resultCode), Result.fail(resultCode, ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("; "));
        return paramError(detail);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<Result<Void>> handleBadRequest(Exception ex) {
        log.warn("请求参数错误: {}", ex.getClass().getSimpleName());
        return paramError(null);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleException(Exception ex) {
        log.error("未捕获异常", ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, Result.fail(ResultCode.SYSTEM_ERROR));
    }

    private ResponseEntity<Result<Void>> paramError(String detail) {
        ResultCode resultCode = ResultCode.PARAM_ERROR;
        String message = (detail == null || detail.isBlank()) ? resultCode.getMessage() : detail;
        return build(HttpStatus.BAD_REQUEST, Result.fail(resultCode, message));
    }

    private ResponseEntity<Result<Void>> build(HttpStatus status, Result<Void> body) {
        return ResponseEntity.status(status).body(body);
    }

    /**
     * 段位编码 → HTTP 状态：code / 100（40001→400、40101→401、40901→409、50001→500）。
     * 解析不到或非错误码时兜底 500，绝不返回"业务错误配 200"。
     */
    static HttpStatus httpStatusOf(ResultCode resultCode) {
        HttpStatus status = HttpStatus.resolve(resultCode.getCode() / 100);
        return (status != null && status.isError()) ? status : HttpStatus.INTERNAL_SERVER_ERROR;
    }
}