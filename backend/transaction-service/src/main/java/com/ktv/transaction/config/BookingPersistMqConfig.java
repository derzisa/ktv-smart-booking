package com.ktv.transaction.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * V4 落库 MQ 拓扑配置：只负责交换机/队列/绑定声明，
 * 只有 {@code booking.persist.mq.enabled=true} 才装配并声明。
 *
 * <pre>
 * ktv.booking.persist.exchange (direct)
 *  ├─ routing booking.persist       → ktv.booking.persist.queue（主消费队列）
 *  │                                        └─ 死信 → exchange / routing booking.persist.dlq
 *  └─ routing booking.persist.dlq   → ktv.booking.persist.dlq（死信队列）
 * </pre>
 *
 * <p>与超时关单队列完全独立：V4 落库不需要延迟，消息直接进主消费队列，无延迟队列；
 * 两个 MQ 开关（booking.timeout.mq.enabled / booking.persist.mq.enabled）互不绑定。
 */
@Configuration
@ConditionalOnProperty(prefix = "booking.persist.mq", name = "enabled", havingValue = "true")
public class BookingPersistMqConfig {

    /** V4 落库统一 direct 交换机（主队列与死信队列共用） */
    public static final String EXCHANGE = "ktv.booking.persist.exchange";

    /** 主消费队列：消费者在此接收落库消息，消费异常死信到 DLQ */
    public static final String MAIN_QUEUE = "ktv.booking.persist.queue";

    /** 死信队列：主队列消费失败/解析失败的消息落这里，人工排查/重投 */
    public static final String DLQ = "ktv.booking.persist.dlq";

    /** 发布落库消息的 routing key */
    public static final String ROUTING_MAIN = "booking.persist";

    /** 主消费队列死信转发到死信队列的 routing key */
    public static final String ROUTING_DLQ = "booking.persist.dlq";

    @Bean
    public Declarables persistMqDeclarables() {
        DirectExchange exchange = new DirectExchange(EXCHANGE, true, false);

        Queue mainQueue = QueueBuilder.durable(MAIN_QUEUE)
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(ROUTING_DLQ)
                .build();

        Queue dlq = QueueBuilder.durable(DLQ).build();

        Binding mainBinding = BindingBuilder.bind(mainQueue).to(exchange).with(ROUTING_MAIN);
        Binding dlqBinding = BindingBuilder.bind(dlq).to(exchange).with(ROUTING_DLQ);

        return new Declarables(exchange, mainQueue, dlq, mainBinding, dlqBinding);
    }
}
