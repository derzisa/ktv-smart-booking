package com.ktv.ai.config;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import feign.Response;
import feign.codec.ErrorDecoder;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.Map;

/**
 * Feign 非 2xx 错误解码：解析下游统一响应体 {@code Result{code,message,data}}，
 * 抛出 {@code new BizException(ResultCode.fromCode(code), message)}，保留下游业务码与原文案
 * （如 40901/40905/40906/40401/40302/40902/40001），禁止一律变 50001；响应体不可解析时退回 50001。
 */
@Slf4j
public class FeignErrorDecoder implements ErrorDecoder {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override
    public Exception decode(String methodKey, Response response) {
        BizException fromBody = parseBizException(response);
        if (fromBody != null) {
            return fromBody;
        }
        // 响应体缺失/不可解析：按 HTTP 状态兜底（404 → 40401；其余 50001）
        if (response.status() == 404) {
            return new BizException(ResultCode.NOT_FOUND);
        }
        return new BizException(ResultCode.SYSTEM_ERROR, "调用下游服务失败: HTTP " + response.status());
    }

    /** 解析响应体 Result 体；成功解析出业务码时返回 BizException，否则返回 null。 */
    private static BizException parseBizException(Response response) {
        if (response == null || response.body() == null) {
            return null;
        }
        try (InputStream in = response.body().asInputStream()) {
            byte[] bytes = in.readAllBytes();
            if (bytes.length == 0) {
                return null;
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> body = JSON.readValue(bytes, Map.class);
            if (body == null) {
                return null;
            }
            Object codeRaw = body.get("code");
            if (!(codeRaw instanceof Number number)) {
                return null;
            }
            int code = number.intValue();
            ResultCode resultCode = ResultCode.fromCode(code);
            Object messageRaw = body.get("message");
            String message = messageRaw instanceof String text && !text.isBlank()
                    ? text : resultCode.getMessage();
            return new BizException(resultCode, message);
        } catch (Exception ex) {
            // 响应体不可解析：只记类型，不打印响应体
            log.warn("Feign错误响应体解析失败: {}", ex.getClass().getSimpleName());
            return null;
        }
    }
}
