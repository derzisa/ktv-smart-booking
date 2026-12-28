package com.ktv.ai.config;

import feign.Request;
import feign.codec.Decoder;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

/**
 * OpenFeign 超时与错误解码：连接 2s / 读取 5s（覆盖 sync 建单与 async 500ms 等待）；
 * 非 2xx 由 {@link FeignErrorDecoder} 解析下游 Result{code,message} 并保留下游业务码与原文案。
 */
@Configuration(proxyBeanMethods = false)
public class FeignConfig {

    @Bean
    public Request.Options feignRequestOptions() {
        return new Request.Options(
                Duration.ofSeconds(2),
                Duration.ofSeconds(5),
                true
        );
    }

    @Bean
    public ErrorDecoder feignErrorDecoder() {
        return new FeignErrorDecoder();
    }

    @Bean
    public Decoder feignDecoder(JsonMapper jsonMapper) {
        return new FeignJsonDecoder(jsonMapper);
    }
}
