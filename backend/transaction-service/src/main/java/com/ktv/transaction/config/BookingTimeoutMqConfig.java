package com.ktv.transaction.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 超时关单 MQ 拓扑配置：只负责交换机/队列/绑定声明，
 * 只有 {@code booking.timeout.mq.enabled=true} 才装配并声明队列。
 *
 * <pre>
 * ktv.booking.timeout.exchange (direct)
 *  ├─ routing booking.timeout.delay → ktv.booking.timeout.delay.queue（无消费者，队列级 TTL）
 *  │                                        └─ 死信 → exchange / routing booking.timeout
 *  ├─ routing booking.timeout       → ktv.booking.timeout.queue（主消费队列）
 *  │                                        └─ 死信 → exchange / routing booking.timeout.dlq
 *  └─ routing booking.timeout.dlq   → ktv.booking.timeout.dlq（死信队列）
 * </pre>
 *
 * <p>为什么用「队列级 TTL + 死信交换机（DLX）」而不是单条消息 TTL：RabbitMQ 只会在队头检查
 * 单条消息 TTL，后面先到期的短 TTL 消息会被前面长 TTL 消息阻塞（队头阻塞），延迟时间不可控；
 * 队列级 TTL 让整条延迟队列按统一时长过期，过期后由 broker 原子转发到主消费队列，语义简单可靠。
 *
 * <p>运维注意：队列的 {@code x-message-ttl} 只在首次创建队列时生效，之后在 broker 上不可修改；
 * 本地要把 15 分钟改短做验证，必须先删除延迟队列（管理台或 {@code rabbitmqctl delete_queue}）
 * 或清空 RabbitMQ 数据卷后重启服务，否则仍按旧 TTL 生效。
 */
@Configuration
@ConditionalOnProperty(prefix = "booking.timeout.mq", name = "enabled", havingValue = "true")
public class BookingTimeoutMqConfig {

    /** 超时关单统一 direct 交换机（延迟队列、主队列、死信队列共用） */
    public static final String EXCHANGE = "ktv.booking.timeout.exchange";

    /** 延迟队列：只存消息不消费，队列级 TTL 到期后死信转发到主消费队列 */
    public static final String DELAY_QUEUE = "ktv.booking.timeout.delay.queue";

    /** 主消费队列：消费者在此接收到期消息，消费异常死信到 DLQ */
    public static final String MAIN_QUEUE = "ktv.booking.timeout.queue";

    /** 死信队列：主队列消费失败的消息落这里，人工排查/重投 */
    public static final String DLQ = "ktv.booking.timeout.dlq";

    /** 发布延迟消息的 routing key */
    public static final String ROUTING_DELAY = "booking.timeout.delay";

    /** 延迟队列死信转发到主消费队列的 routing key */
    public static final String ROUTING_MAIN = "booking.timeout";

    /** 主消费队列死信转发到死信队列的 routing key */
    public static final String ROUTING_DLQ = "booking.timeout.dlq";

    @Bean
    public Declarables timeoutMqDeclarables(@Value("${booking.timeout.mq.delay-ms:900000}") long delayMs) {
        DirectExchange exchange = new DirectExchange(EXCHANGE, true, false);

        Queue delayQueue = QueueBuilder.durable(DELAY_QUEUE)
                .withArgument("x-message-ttl", delayMs)
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(ROUTING_MAIN)
                .build();

        Queue mainQueue = QueueBuilder.durable(MAIN_QUEUE)
                .deadLetterExchange(EXCHANGE)
                .deadLetterRoutingKey(ROUTING_DLQ)
                .build();

        Queue dlq = QueueBuilder.durable(DLQ).build();

        Binding delayBinding = BindingBuilder.bind(delayQueue).to(exchange).with(ROUTING_DELAY);
        Binding mainBinding = BindingBuilder.bind(mainQueue).to(exchange).with(ROUTING_MAIN);
        Binding dlqBinding = BindingBuilder.bind(dlq).to(exchange).with(ROUTING_DLQ);

        return new Declarables(exchange, delayQueue, mainQueue, dlq, delayBinding, mainBinding, dlqBinding);
    }
}
