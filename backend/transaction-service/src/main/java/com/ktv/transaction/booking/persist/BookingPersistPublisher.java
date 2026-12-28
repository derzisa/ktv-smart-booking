package com.ktv.transaction.booking.persist;

import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.config.BookingPersistMqConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * V4 异步落库消息发布器：Bean 始终存在。
 *
 * <p>发送条件：仅当 {@code booking.persist.mode=async} 且 {@code booking.persist.mq.enabled=true}
 * 才发送；任一不满足即完全 no-op（不触碰 RabbitTemplate、不建立 MQ 连接）。
 *
 * <p>可靠性：{@code messageId=String.valueOf(id)}、{@code deliveryMode=PERSISTENT}、
 * {@code contentType=application/json}；{@link CorrelationData} future 接收 confirm，
 * returns 回调接收不可路由消息（仅 enabled 时注册）；nack/return/异常只记日志，绝不向调用方抛。
 *
 * <p>{@link #publishAndAwait(PersistMessage)} 短等 confirm 500ms：
 * ack → {@link PersistPublishResult#ACKED}；nack/发送异常 → {@link PersistPublishResult#FAILED}；
 * confirm 超时或结果不明 → {@link PersistPublishResult#UNKNOWN}（不回退，避免双写）。
 */
@Slf4j
@Component
public class BookingPersistPublisher {

    /** 短等 confirm 超时：500ms（超时按 UNKNOWN 走轮询，不回退 sync 避免双写） */
    private static final long CONFIRM_TIMEOUT_MS = 500L;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RabbitTemplate rabbitTemplate;
    private final boolean enabled;

    public BookingPersistPublisher(RabbitTemplate rabbitTemplate,
                                   @Value("${booking.persist.mode:sync}") String mode,
                                   @Value("${booking.persist.mq.enabled:false}") boolean mqEnabled) {
        this.rabbitTemplate = rabbitTemplate;
        this.enabled = PersistMode.parse(mode) == PersistMode.ASYNC && mqEnabled;
        if (enabled) {
            // mandatory=true 下不可路由消息会回调这里，只记 ERROR；任一开关不满足时不碰 RabbitTemplate
            rabbitTemplate.setReturnsCallback(this::onReturned);
        }
    }

    private void onReturned(ReturnedMessage returned) {
        log.error("V4落库MQ消息不可路由，未进入任何队列 exchange={} routingKey={} replyCode={} replyText={} messageId={}",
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
     * 发送 V4 落库消息并短等 confirm（500ms），返回明确结果供 API 端分流 202 / 回落 sync。
     *
     * <p>开关不满足时 no-op 返回 {@link PersistPublishResult#FAILED}（API 不会在未启用时调用）。
     */
    public PersistPublishResult publishAndAwait(PersistMessage message) {
        if (!enabled || message == null) {
            return PersistPublishResult.FAILED;
        }
        Long bookingId = message.id();
        String messageId = String.valueOf(bookingId);
        String payload = JSON.writeValueAsString(message);
        CorrelationData correlation = new CorrelationData(messageId);
        // confirm 回调：ack 记 INFO，nack/异常记 ERROR；只记日志，不影响调用方
        correlation.getFuture().whenComplete((confirm, throwable) -> {
            if (throwable != null) {
                log.error("V4落库MQ消息发布确认异常 bookingId={} roomId={} messageId={}：{}",
                        bookingId, message.roomId(), messageId, throwable.toString());
            } else if (confirm != null && confirm.isAck()) {
                log.info("V4落库MQ消息发布已确认(ack) bookingId={} roomId={} messageId={}",
                        bookingId, message.roomId(), messageId);
            } else {
                log.error("V4落库MQ消息发布被broker拒绝(nack) bookingId={} roomId={} messageId={} reason={}",
                        bookingId, message.roomId(), messageId, confirm == null ? "null" : confirm.getReason());
            }
        });
        try {
            rabbitTemplate.convertAndSend(BookingPersistMqConfig.EXCHANGE, BookingPersistMqConfig.ROUTING_MAIN, payload,
                    msg -> {
                        msg.getMessageProperties().setMessageId(messageId);
                        msg.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                        msg.getMessageProperties().setContentType(MessageProperties.CONTENT_TYPE_JSON);
                        return msg;
                    },
                    correlation);
        } catch (Exception | LinkageError ex) {
            // 发送异常（如连接失败）是确定失败：只记 ERROR，返回 FAILED 供 API 回退 sync
            log.error("V4落库MQ消息发布异常 bookingId={} roomId={} messageId={}：{}",
                    bookingId, message.roomId(), messageId, ex.toString());
            return PersistPublishResult.FAILED;
        }
        try {
            CorrelationData.Confirm confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (confirm == null) {
                log.warn("V4落库MQ消息发布确认结果为空，按UNKNOWN走轮询 bookingId={} messageId={}",
                        bookingId, messageId);
                return PersistPublishResult.UNKNOWN;
            }
            return confirm.isAck() ? PersistPublishResult.ACKED : PersistPublishResult.FAILED;
        } catch (TimeoutException ex) {
            // 超时结果不明：不回退 sync（避免消息可能已落库造成双写），返回 UNKNOWN 走轮询
            log.warn("V4落库MQ消息发布确认超时({}ms)，按UNKNOWN走轮询 bookingId={} roomId={} messageId={}",
                    CONFIRM_TIMEOUT_MS, bookingId, message.roomId(), messageId);
            return PersistPublishResult.UNKNOWN;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.error("V4落库MQ消息发布确认被中断，按UNKNOWN走轮询 bookingId={} messageId={}：{}",
                    bookingId, messageId, ex.toString());
            return PersistPublishResult.UNKNOWN;
        } catch (Exception ex) {
            // future 异常等结果不明：同样按 UNKNOWN，不释放 hold 不回退
            log.error("V4落库MQ消息发布确认异常，按UNKNOWN走轮询 bookingId={} messageId={}：{}",
                    bookingId, messageId, ex.toString());
            return PersistPublishResult.UNKNOWN;
        }
    }
}
