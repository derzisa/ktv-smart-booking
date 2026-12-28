package com.ktv.common.exception;

/**
 * 业务异常：携带 ResultCode，由 GlobalExceptionHandler 统一转成
 * {code,message,data} 三字段响应 + 真实 HTTP 状态（见 AGENTS §2.4）。
 * 业务代码禁止手写数字码，一律用 ResultCode 枚举。
 */
public class BizException extends RuntimeException {

    private final ResultCode resultCode;

    public BizException(ResultCode resultCode) {
        super(resultCode.getMessage());
        this.resultCode = resultCode;
    }

    public BizException(ResultCode resultCode, String message) {
        super(message);
        this.resultCode = resultCode;
    }

    public ResultCode getResultCode() {
        return resultCode;
    }
}