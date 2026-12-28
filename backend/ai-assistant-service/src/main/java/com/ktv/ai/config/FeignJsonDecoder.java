package com.ktv.ai.config;

import feign.Response;
import feign.codec.DecodeException;
import feign.codec.Decoder;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;

/**
 * Feign 响应解码：用应用上下文统一配置的 JsonMapper（ktv-common JacksonConfig：
 * LocalDateTime 兼容 +08:00 偏移、Long 字符串等）解码下游 Result 体，避免 Feign 默认解码器
 * 退回裸 Jackson 导致带 +08:00 的时间字段反序列化失败。
 */
public class FeignJsonDecoder implements Decoder {

    private final JsonMapper jsonMapper;

    public FeignJsonDecoder(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Override
    public Object decode(Response response, Type type) throws IOException {
        if (response.body() == null) {
            return null;
        }
        byte[] bytes;
        try (InputStream in = response.body().asInputStream()) {
            bytes = in.readAllBytes();
        }
        if (bytes.length == 0) {
            return null;
        }
        try {
            JavaType javaType = jsonMapper.constructType(type);
            return jsonMapper.readValue(bytes, javaType);
        } catch (Exception ex) {
            throw new DecodeException(response.status(),
                    "响应体反序列化失败: " + ex.getClass().getSimpleName(), response.request(), ex);
        }
    }
}
