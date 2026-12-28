package com.ktv.common.result;

import com.ktv.common.exception.ResultCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 统一响应壳子：只有 code / message / data 三字段。
 * code=0 成功，其余见 ResultCode；HTTP 状态码另行真实返回，traceId 走响应头不进 body。
 * data 可为 null（没数据 ≠ 没壳子）。
 * 注意：不要加 isXxx()/getXxx() 形式的额外方法，会被 Jackson 序列化成多余字段。
 */
@Getter
@Setter
public class Result<T> {

    private int code;
    private String message;
    private T data;

    public Result() {
    }

    public Result(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> Result<T> ok() {
        return ok(null);
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(ResultCode.SUCCESS.getCode(), ResultCode.SUCCESS.getMessage(), data);
    }

    public static <T> Result<T> fail(ResultCode resultCode) {
        return new Result<>(resultCode.getCode(), resultCode.getMessage(), null);
    }

    public static <T> Result<T> fail(ResultCode resultCode, String message) {
        return new Result<>(resultCode.getCode(), message, null);
    }
}