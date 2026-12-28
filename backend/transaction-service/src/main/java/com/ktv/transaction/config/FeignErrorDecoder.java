package com.ktv.transaction.config;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.util.FeignResponses;
import feign.Response;
import feign.codec.ErrorDecoder;

/**
 * Feign 非 2xx 语义统一映射：
 * <ul>
 *   <li>下游 404 → {@link ResultCode#NOT_FOUND}（HTTP 404 / code=40401）；</li>
 *   <li>其余非 2xx → {@link ResultCode#SYSTEM_ERROR}（HTTP 500 / code=50001）。</li>
 * </ul>
 * 200 但业务码异常仍由 {@link FeignResponses} 守门，本类不处理 2xx。
 * 注意：不能返回 null，否则 Feign 会退回默认异常（404 再次变成 50001）。
 */
public class FeignErrorDecoder implements ErrorDecoder {

    @Override
    public Exception decode(String methodKey, Response response) {
        if (response.status() == 404) {
            return new BizException(ResultCode.NOT_FOUND);
        }
        return new BizException(ResultCode.SYSTEM_ERROR, "调用下游服务失败: HTTP " + response.status());
    }
}
