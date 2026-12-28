package com.ktv.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * AI 智能预约助手独立微服务（端口 8084，从 transaction-service 抽取）。
 *
 * <p>负责对外 /api/ai/**（chat / chat/cancel / confirm）与 Spring AI Function Calling 工具编排；
 * 无数据库、无 MQ、无 MyBatis；只读数据经 Feign 调 store-service，预约写链路经 Feign 调
 * transaction-service 内部接口 /internal/ai/**；会话 / pending / 取消标记 / 限流仍存 Redis（key 与 TTL 不变）。
 */
@SpringBootApplication
@EnableFeignClients
public class AiAssistantServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiAssistantServiceApplication.class, args);
    }
}
