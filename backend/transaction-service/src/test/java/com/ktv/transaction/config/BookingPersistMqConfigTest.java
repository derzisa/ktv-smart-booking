package com.ktv.transaction.config;

import com.ktv.transaction.booking.persist.BookingPersistListener;
import com.ktv.transaction.booking.persist.BookingPersistPublisher;
import com.ktv.transaction.booking.persist.BookingPersistService;
import com.ktv.transaction.booking.persist.ReservationStatusStore;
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
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 条件装配与拓扑单测（不依赖 RabbitMQ）：V4 开关默认 false 不声明拓扑/不注册监听器；
 * enabled=true 时声明独立 exchange + 主队列（死信→DLQ）+ DLQ + 2 绑定；两开关全关时无任何 MQ 监听器 Bean。
 */
@DisplayName("BookingPersistMqConfig 条件装配与拓扑")
class BookingPersistMqConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(RabbitTemplate.class, () -> mock(RabbitTemplate.class))
            .withBean(BookingSchedulerTxService.class, () -> mock(BookingSchedulerTxService.class))
            .withBean(BookingGateway.class, () -> mock(BookingGateway.class))
            .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
            .withBean(BookingPersistService.class, () -> mock(BookingPersistService.class))
            .withBean(ReservationStatusStore.class, () -> mock(ReservationStatusStore.class))
            .withUserConfiguration(
                    BookingPersistMqConfig.class, BookingPersistPublisher.class, BookingPersistListener.class,
                    BookingTimeoutMqConfig.class, TimeoutMessagePublisher.class, TimeoutMessageListener.class);

    @Test
    @DisplayName("默认两开关全关：无任何 MQ 监听器 Bean，不声明拓扑，发布器仍存在")
    void bothSwitchesOffNoListenersOrTopology() {
        runner.run(context -> {
            assertTrue(context.containsBean("bookingPersistPublisher"));
            assertTrue(context.containsBean("timeoutMessagePublisher"));
            assertTrue(context.getBeansWithAnnotation(RabbitListener.class).isEmpty(),
                    "两开关全关时不得注册任何 @RabbitListener Bean");
            assertFalse(context.containsBean("bookingPersistListener"));
            assertFalse(context.containsBean("timeoutMessageListener"));
            assertFalse(context.containsBean("persistMqDeclarables"));
            assertFalse(context.containsBean("timeoutMqDeclarables"));
            assertTrue(context.getBeansOfType(Queue.class).isEmpty());
            assertTrue(context.getBeansOfType(DirectExchange.class).isEmpty());
            assertTrue(context.getBeansOfType(Binding.class).isEmpty());
        });
    }

    @Test
    @DisplayName("显式 persist.mq=false + timeout.mq=false：无任何 MQ 监听器 Bean")
    void explicitBothFalseNoListeners() {
        runner.withPropertyValues(
                        "booking.persist.mq.enabled=false",
                        "booking.timeout.mq.enabled=false")
                .run(context -> {
                    assertTrue(context.getBeansWithAnnotation(RabbitListener.class).isEmpty());
                    assertTrue(context.getBeansOfType(Declarables.class).isEmpty());
                    assertTrue(context.getBeansOfType(Queue.class).isEmpty());
                });
    }

    @Test
    @DisplayName("persist.mq.enabled=true：声明独立 direct exchange + 主队列(DLX→DLQ) + DLQ + 2 绑定，仅注册 V4 监听器")
    void enabledDeclaresPersistTopology() {
        runner.withPropertyValues("booking.persist.mq.enabled=true")
                .run(context -> {
                    assertTrue(context.containsBean("bookingPersistListener"));
                    assertFalse(context.containsBean("timeoutMessageListener"));
                    Declarables declarables = context.getBean(Declarables.class);
                    Collection<Declarable> all = declarables.getDeclarables();

                    DirectExchange exchange = all.stream()
                            .filter(DirectExchange.class::isInstance)
                            .map(DirectExchange.class::cast)
                            .findFirst()
                            .orElseThrow();
                    assertEquals("ktv.booking.persist.exchange", exchange.getName());
                    assertTrue(exchange.isDurable());
                    assertFalse(exchange.isAutoDelete());

                    assertEquals(2, all.stream().filter(Queue.class::isInstance).count());
                    Queue mainQueue = queue(all, "ktv.booking.persist.queue");
                    assertEquals("ktv.booking.persist.exchange",
                            mainQueue.getArguments().get("x-dead-letter-exchange"));
                    assertEquals("booking.persist.dlq",
                            mainQueue.getArguments().get("x-dead-letter-routing-key"));
                    assertTrue(mainQueue.isDurable());
                    assertFalse(mainQueue.isAutoDelete());

                    Queue dlq = queue(all, "ktv.booking.persist.dlq");
                    assertTrue(dlq.isDurable());
                    assertFalse(dlq.isAutoDelete());

                    assertEquals(2, all.stream().filter(Binding.class::isInstance).count());
                    assertTrue(all.stream().filter(Binding.class::isInstance).map(Binding.class::cast)
                            .anyMatch(b -> "booking.persist".equals(b.getRoutingKey())
                                    && "ktv.booking.persist.queue".equals(b.getDestination())));
                    assertTrue(all.stream().filter(Binding.class::isInstance).map(Binding.class::cast)
                            .anyMatch(b -> "booking.persist.dlq".equals(b.getRoutingKey())
                                    && "ktv.booking.persist.dlq".equals(b.getDestination())));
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
