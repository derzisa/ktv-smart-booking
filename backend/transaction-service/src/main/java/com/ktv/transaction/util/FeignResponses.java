package com.ktv.transaction.util;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;

/** Feign 返回值守门：HTTP 失败由 Feign 抛异常；200 但业务码/数据异常也必须明确失败。 */
public final class FeignResponses {

    private FeignResponses() {
    }

    public static <T> T requireData(Result<T> response, String resource) {
        if (response == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "读取" + resource + "失败");
        }
        if (response.getCode() == ResultCode.NOT_FOUND.getCode()) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (response.getCode() != ResultCode.SUCCESS.getCode() || response.getData() == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "读取" + resource + "失败");
        }
        return response.getData();
    }
}