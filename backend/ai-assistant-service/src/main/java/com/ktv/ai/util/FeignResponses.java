package com.ktv.ai.util;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;

/**
 * Feign 返回值守门：HTTP 失败由 Feign 抛异常（ErrorDecoder 已保留业务码）；
 * 2xx 但 {@code code != 0} 也必须按业务码抛出（防止业务错误被吞），并保留 message 原文案。
 */
public final class FeignResponses {

    private FeignResponses() {
    }

    /** 要求 data 非空：成功返回 data；code != 0 按 fromCode(code)+message 抛 BizException。 */
    public static <T> T requireData(Result<T> response, String resource) {
        requireSuccess(response, resource);
        if (response.getData() == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "读取" + resource + "失败");
        }
        return response.getData();
    }

    /** 只要求业务成功（data 可为 null，如取消接口 Result&lt;Void&gt;）。 */
    public static void requireSuccess(Result<?> response, String action) {
        if (response == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, action + "失败");
        }
        if (response.getCode() == ResultCode.SUCCESS.getCode()) {
            return;
        }
        ResultCode resultCode = ResultCode.fromCode(response.getCode());
        String message = response.getMessage() == null || response.getMessage().isBlank()
                ? resultCode.getMessage() : response.getMessage();
        throw new BizException(resultCode, message);
    }
}
