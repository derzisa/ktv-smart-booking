package com.ktv.transaction.config;

import feign.Request;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** OpenFeign 全局超时：连接 2s / 读取 3s；非 2xx 统一映射见 FeignErrorDecoder。 */
@Configuration(proxyBeanMethods = false)
public class FeignConfig {

    @Bean
    public Request.Options feignRequestOptions() {
        return new Request.Options(
                Duration.ofSeconds(2),
                Duration.ofSeconds(3),
                true
        );
    }

    /** 下游 404 → 40401；其余非 2xx → 50001；200 业务码仍走 FeignResponses。 */
    @Bean
    public ErrorDecoder feignErrorDecoder() {
        return new FeignErrorDecoder();
    }
}
