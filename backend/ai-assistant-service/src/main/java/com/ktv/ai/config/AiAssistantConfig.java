package com.ktv.ai.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * AI 智能预约助手模型客户端配置。
 *
 * <p>只有 {@code ktv.ai.enabled=true}（环境变量 {@code KTV_AI_ENABLED=true}）才装配：
 * 默认 false 时不创建 ChatClient 等 AI Bean，不连外部模型。
 *
 * <p>模型连接参数在 {@code application.yaml} 的 {@code spring.ai.openai.*}（api-key/base-url/model 全走 env），
 * 重试已压成 1 次（{@code spring.ai.retry.max-attempts=1}）；工具/会话/确认链路统一注入本 Bean。
 */
@Configuration
@ConditionalOnProperty(prefix = "ktv.ai", name = "enabled", havingValue = "true")
public class AiAssistantConfig {

    /** AI 对话客户端：复用 Spring AI 自动配置的 ChatClient.Builder 构建。 */
    @Bean
    public ChatClient aiChatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder.build();
    }
}
