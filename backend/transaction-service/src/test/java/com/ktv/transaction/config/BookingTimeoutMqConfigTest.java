package com.ktv.transaction.config;

import com.ktv.transaction.booking.scheduler.BookingSchedulerTxService;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.timeout.TimeoutMessageListener;
import com.ktv.transaction.booking.timeout.TimeoutMessagePublisher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 条件装配与拓扑单测（不依赖 RabbitMQ）：默认 enabled=false 不声明拓扑/不注册监听器；
 * enabled=true 时按输入契约声明 exchange、3 个 durable 队列、3 个 binding 与 TTL 参数。
 */
@DisplayName("BookingTimeoutMqConfig 条件装配与拓扑")
class BookingTimeoutMqConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(RabbitTemplate.class, () -> mock(RabbitTemplate.class))
            .withBean(BookingSchedulerTxService.class, () -> mock(BookingSchedulerTxService.class))
            .withBean(BookingGateway.class, () -> mock(BookingGateway.class))
            .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
            .withUserConfiguration(BookingTimeoutMqConfig.class, TimeoutMessageListener.class, TimeoutMessagePublisher.class);

    @Test
    @DisplayName("默认 enabled=false：不声明队列/交换机/绑定，不注册监听器，发布器仍存在")
    void disabledByDefaultDoesNotDeclareTopologyOrListener() {
        runner.run(context -> {
            assertTrue(context.containsBean("timeoutMessagePublisher"));
            assertFalse(context.containsBean("timeoutMessageListener"));
            assertFalse(context.containsBean("timeoutMqDeclarables"));
            assertTrue(context.getBeansOfType(Queue.class).isEmpty());
            assertTrue(context.getBeansOfType(DirectExchange.class).isEmpty());
            assertTrue(context.getBeansOfType(Binding.class).isEmpty());
        });
    }

    @Test
    @DisplayName("enabled=true：声明 direct exchange、3 个 durable queue、3 个 binding，TTL 取 delay-ms")
    void enabledDeclaresTopology() {
        runner.withPropertyValues(
                        "booking.timeout.mq.enabled=true",
                        "booking.timeout.mq.delay-ms=5000")
                .run(context -> {
                    assertTrue(context.containsBean("timeoutMessageListener"));
                    Declarables declarables = context.getBean(Declarables.class);
                    Collection<Declarable> all = declarables.getDeclarables();

                    DirectExchange exchange = all.stream()
                            .filter(DirectExchange.class::isInstance)
                            .map(DirectExchange.class::cast)
                            .findFirst()
                            .orElseThrow();
                    assertEquals("ktv.booking.timeout.exchange", exchange.getName());
                    assertTrue(exchange.isDurable());
                    assertFalse(exchange.isAutoDelete());

                    Queue delayQueue = queue(all, "ktv.booking.timeout.delay.queue");
                    assertEquals(5000L, delayQueue.getArguments().get("x-message-ttl"));
                    assertEquals("ktv.booking.timeout.exchange", delayQueue.getArguments().get("x-dead-letter-exchange"));
                    assertEquals("booking.timeout", delayQueue.getArguments().get("x-dead-letter-routing-key"));
                    assertTrue(delayQueue.isDurable());
                    assertFalse(delayQueue.isAutoDelete());

                    Queue mainQueue = queue(all, "ktv.booking.timeout.queue");
                    assertEquals("ktv.booking.timeout.exchange", mainQueue.getArguments().get("x-dead-letter-exchange"));
                    assertEquals("booking.timeout.dlq", mainQueue.getArguments().get("x-dead-letter-routing-key"));
                    assertTrue(mainQueue.isDurable());
                    assertFalse(mainQueue.isAutoDelete());

                    Queue dlq = queue(all, "ktv.booking.timeout.dlq");
                    assertTrue(dlq.isDurable());
                    assertFalse(dlq.isAutoDelete());

                    assertEquals(3, all.stream().filter(Binding.class::isInstance).count());
                });
    }

    private static Queue queue(Collection<Declarable> all, String name) {
        return all.stream()
                .filter(Queue.class::isInstance)
                .map(Queue.class::cast)
                .filter(q -> name.equals(q.getName()))
                .findFirst()
                .orElseThrow();
    }
}
