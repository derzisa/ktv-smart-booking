package com.ktv.ai;

import com.ktv.ai.client.BookingClient;
import com.ktv.ai.client.RoomReadClient;
import com.ktv.ai.client.SetMealReadClient;
import com.ktv.ai.client.StoreReadClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ai-assistant-service 启动上下文冒烟（等价启动验证）：关闭 Nacos 注册与 AI 开关，
 * 断言服务上下文可启动且 4 个 Feign 客户端 Bean 已装配。
 */
@SpringBootTest(properties = {
        "spring.cloud.nacos.discovery.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "ktv.ai.enabled=false"
})
@DisplayName("AiAssistantServiceApplication 上下文冒烟")
class AiAssistantServiceApplicationTest {

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("上下文启动成功：BookingClient / StoreReadClient / RoomReadClient / SetMealReadClient 已装配，AI 关闭时无 ChatClient")
    void contextLoadsWithFeignClients() {
        assertNotNull(context);
        assertTrue(context.getBean(BookingClient.class) != null);
        assertTrue(context.getBean(StoreReadClient.class) != null);
        assertTrue(context.getBean(RoomReadClient.class) != null);
        assertTrue(context.getBean(SetMealReadClient.class) != null);
        // ktv.ai.enabled=false：AiAssistantConfig 条件不满足，不创建 ChatClient Bean
        assertTrue(context.getBeanNamesForType(org.springframework.ai.chat.client.ChatClient.class).length == 0);
    }
}
