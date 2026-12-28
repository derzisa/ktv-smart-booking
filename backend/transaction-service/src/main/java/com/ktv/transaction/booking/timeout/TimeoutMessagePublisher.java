package com.ktv.transaction.booking.timeout;

import com.ktv.transaction.booking.record.TimeoutMessage;
import com.ktv.transaction.config.BookingTimeoutMqConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 超时关单延迟消息发布器：Bean 始终存在，开关关闭完全 no-op，不触碰 RabbitTemplate、不建立 MQ 连接。
 *
 * <p>发布端可靠性：消息设置 {@code messageId=bookingId}、{@code deliveryMode=PERSISTENT}、
 * {@code contentType=application/json}；通过 {@link CorrelationData} 的 future 接收 publisher confirm，
 * 通过 returns 回调接收不可路由消息（配合 yaml 的 {@code publisher-returns=true} + {@code template.mandatory=true}）。
 *
 * <p>失败策略：发布异常、confirm nack、return 一律只记 ERROR 并吞掉，绝不向调用方抛出——
 * 下单成功返回优先，过期单由 30s 扫描兜底；开关 {@code booking.timeout.mq.enabled=false} 回滚即回纯扫描。
 */
@Slf4j
@Component
public class TimeoutMessagePublisher {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RabbitTemplate rabbitTemplate;
    private final boolean enabled;

    public TimeoutMessagePublisher(RabbitTemplate rabbitTemplate,
                                   @Value("${booking.timeout.mq.enabled:false}") boolean enabled) {
        this.rabbitTemplate = rabbitTemplate;
        this.enabled = enabled;
        if (enabled) {
            // mandatory=true 下不可路由消息会回调这里，只记 ERROR；关闭开关时不碰 RabbitTemplate
            rabbitTemplate.setReturnsCallback(this::onReturned);
        }
    }

    private void onReturned(ReturnedMessage returned) {
        log.error("超时关单MQ消息不可路由，未进入任何队列 exchange={} routingKey={} replyCode={} replyText={} messageId={}",
                returned.getExchange(), returned.getRoutingKey(), returned.getReplyCode(), returned.getReplyText(),
                messageIdOf(returned));
    }

    private static String messageIdOf(ReturnedMessage returned) {
        if (returned.getMessage() == null || returned.getMessage().getMessageProperties() == null) {
            return null;
        }
        return returned.getMessage().getMessageProperties().getMessageId();
    }

    /**
     * 发送超时关单延迟消息：发到统一 exchange，routing key=booking.timeout.delay，
     * 先进入延迟队列按队列级 TTL 等待，到期后由 DLX 转发到主消费队列。
     */
    public void publish(Long bookingId, Long roomId) {
        if (!enabled) {
            return;
        }
        String messageId = String.valueOf(bookingId);
        String payload = JSON.writeValueAsString(new TimeoutMessage(bookingId, roomId));
        CorrelationData correlation = new CorrelationData(messageId);
        // confirm 回调：ack 记 INFO，nack/异常记 ERROR；都只记日志，不影响下单
        correlation.getFuture().whenComplete((confirm, throwable) -> {
            if (throwable != null) {
                log.error("超时关单MQ消息发布确认异常 bookingId={} roomId={} messageId={}：{}",
                        bookingId, roomId, messageId, throwable.toString());
            } else if (confirm != null && confirm.isAck()) {
                log.info("超时关单MQ消息发布已确认(ack) bookingId={} roomId={} messageId={}",
                        bookingId, roomId, messageId);
            } else {
                log.error("超时关单MQ消息发布被broker拒绝(nack) bookingId={} roomId={} messageId={} reason={}",
                        bookingId, roomId, messageId, confirm == null ? "null" : confirm.getReason());
            }
        });
        try {
            rabbitTemplate.convertAndSend(BookingTimeoutMqConfig.EXCHANGE, BookingTimeoutMqConfig.ROUTING_DELAY, payload,
                    message -> {
                        message.getMessageProperties().setMessageId(messageId);
                        message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                        message.getMessageProperties().setContentType(MessageProperties.CONTENT_TYPE_JSON);
                        return message;
                    },
                    correlation);
        } catch (Exception | LinkageError ex) {
            // 发布异常只记 ERROR，不向上抛：下单绝不受影响，过期单由 30s 扫描兜底
            log.error("超时关单MQ消息发布异常 bookingId={} roomId={} messageId={}：{}",
                    bookingId, roomId, messageId, ex.toString());
        }
    }
}
