package com.ktv.transaction.booking.timeout;

import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.record.TimeoutMessage;
import com.ktv.transaction.booking.scheduler.BookingSchedulerTxService;
import com.ktv.transaction.config.BookingTimeoutMqConfig;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * 超时关单延迟消息消费者：只有 {@code booking.timeout.mq.enabled=true} 才注册监听器。
 *
 * <p>只调用现有 {@link BookingSchedulerTxService#expire(Long, Long)} 与
 * {@link BookingGateway#onBookingExpired(Long, Long)}，仅 {@code expire} 返回 true 才清 Redis 座位占位。
 *
 * <p>可靠性约定：
 * <ul>
 *   <li>手动 ack：每条分支都必须 basicAck 或 basicNack，否则 prefetch=1 会卡死消费；</li>
 *   <li>去重：处理前只读查 {@code ktv:booking:timeout:dedup:{messageId}}，命中直接 ack 跳过；
 *       处理正常完成（expire true/false 都算）后才 SETNX + TTL 24h；Redis 异常 WARN 后 fail-open，
 *       DB {@code expirePending} 条件更新是最终幂等兜底；</li>
 *   <li>失败重试：异常时若已重试次数 &lt; max-retries，则带 {@code x-timeout-retry} 计数头重投主队列并 ack 原消息；
 *       达到上限则 basicNack(requeue=false) 经主队列 DLX 进 {@code ktv.booking.timeout.dlq}。</li>
 * </ul>
 * 重试上限默认 3：总尝试次数 = 1 次首投 + 最多 3 次重试（共 4 次）。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "booking.timeout.mq", name = "enabled", havingValue = "true")
public class TimeoutMessageListener {

    /** 去重 key 前缀：完整 key = ktv:booking:timeout:dedup:{messageId} */
    public static final String DEDUP_KEY_PREFIX = "ktv:booking:timeout:dedup:";
    /** 去重 key TTL：24 小时（覆盖订单支付超时窗口，过期后 DB 条件更新仍兜底） */
    private static final Duration DEDUP_TTL = Duration.ofHours(24);
    /** 重试次数消息头：首投无此头视为 0，每次重投 +1 */
    public static final String RETRY_HEADER = "x-timeout-retry";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final BookingSchedulerTxService bookingSchedulerTxService;
    private final BookingGateway bookingGateway;
    private final StringRedisTemplate stringRedisTemplate;
    private final int maxRetries;

    public TimeoutMessageListener(BookingSchedulerTxService bookingSchedulerTxService,
                                  BookingGateway bookingGateway,
                                  StringRedisTemplate stringRedisTemplate,
                                  @Value("${booking.timeout.mq.max-retries:3}") int maxRetries) {
        this.bookingSchedulerTxService = bookingSchedulerTxService;
        this.bookingGateway = bookingGateway;
        this.stringRedisTemplate = stringRedisTemplate;
        this.maxRetries = maxRetries;
    }

    @RabbitListener(queues = BookingTimeoutMqConfig.MAIN_QUEUE)
    public void onMessage(Message amqpMessage, Channel channel) throws IOException {
        MessageProperties props = amqpMessage.getMessageProperties();
        long deliveryTag = props.getDeliveryTag();
        int retryCount = retryCountOf(props);

        TimeoutMessage message;
        try {
            String body = new String(amqpMessage.getBody(), StandardCharsets.UTF_8);
            message = JSON.readValue(body, TimeoutMessage.class);
        } catch (Exception ex) {
            handleFailure(channel, amqpMessage, deliveryTag, null, null, retryCount, "消息解析失败", ex);
            return;
        }

        Long bookingId = message.bookingId();
        Long roomId = message.roomId();
        String messageId = resolveMessageId(props.getMessageId(), bookingId);

        // 1、处理前只读查去重 key：命中说明此前已成功处理过，直接 ack 跳过（不得先登记再处理）
        if (messageId != null) {
            String dedupKey = DEDUP_KEY_PREFIX + messageId;
            try {
                if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(dedupKey))) {
                    log.info("超时关单MQ消息重复，跳过 bookingId={} roomId={} messageId={} retry={}",
                            bookingId, roomId, messageId, retryCount);
                    channel.basicAck(deliveryTag, false);
                    return;
                }
            } catch (Exception ex) {
                // 去重组件挂掉不能阻断关单：WARN 后 fail-open，DB expirePending 条件更新是最终幂等
                log.warn("超时关单MQ去重检查失败，fail-open 继续处理 bookingId={} roomId={} messageId={} retry={}：{}",
                        bookingId, roomId, messageId, retryCount, ex.toString());
            }
        }

        // 2、调用现有 expire（仅 true 才清 Redis 座位占位）；异常走重试/DLQ 分支
        boolean expired;
        try {
            expired = bookingSchedulerTxService.expire(bookingId, roomId);
            if (expired) {
                bookingGateway.onBookingExpired(roomId, bookingId);
            }
        } catch (Exception ex) {
            handleFailure(channel, amqpMessage, deliveryTag, bookingId, roomId, retryCount, "关单处理异常", ex);
            return;
        }

        // 3、处理正常完成（expire true/false 都算）后才写去重 key（SETNX + TTL 24h）；写失败只 WARN 仍 ack
        if (messageId != null) {
            String dedupKey = DEDUP_KEY_PREFIX + messageId;
            try {
                stringRedisTemplate.opsForValue().setIfAbsent(dedupKey, "1", DEDUP_TTL);
            } catch (Exception ex) {
                log.warn("超时关单MQ去重登记失败（DB 幂等兜底） bookingId={} roomId={} messageId={} retry={}：{}",
                        bookingId, roomId, messageId, retryCount, ex.toString());
            }
        }

        log.info("超时关单MQ消息已消费 bookingId={} roomId={} messageId={} retry={} expired={}",
                bookingId, roomId, messageId, retryCount, expired);
        channel.basicAck(deliveryTag, false);
    }

    /**
     * 失败处理：未达上限则带重试计数头重投主队列并 ack 原消息；达到上限则 nack(requeue=false) 进 DLQ。
     */
    private void handleFailure(Channel channel, Message amqpMessage, long deliveryTag,
                               Long bookingId, Long roomId, int retryCount, String reason, Exception ex)
            throws IOException {
        if (retryCount < maxRetries) {
            int nextRetry = retryCount + 1;
            String messageId = resolveMessageId(amqpMessage.getMessageProperties().getMessageId(), bookingId);
            try {
                Map<String, Object> headers = new HashMap<>();
                if (amqpMessage.getMessageProperties().getHeaders() != null) {
                    headers.putAll(amqpMessage.getMessageProperties().getHeaders());
                }
                headers.put(RETRY_HEADER, nextRetry);
                AMQP.BasicProperties.Builder builder = new AMQP.BasicProperties.Builder()
                        .deliveryMode(MessageDeliveryMode.toInt(MessageDeliveryMode.PERSISTENT))
                        .contentType(MessageProperties.CONTENT_TYPE_JSON)
                        .headers(headers);
                if (messageId != null) {
                    builder.messageId(messageId);
                }
                channel.basicPublish("", BookingTimeoutMqConfig.MAIN_QUEUE, builder.build(), amqpMessage.getBody());
                log.warn("超时关单MQ消费失败，重投主队列 bookingId={} roomId={} retry={} nextRetry={} maxRetries={} reason={}：{}",
                        bookingId, roomId, retryCount, nextRetry, maxRetries, reason, ex.toString());
            } catch (Exception publishEx) {
                // 重投失败不能再 ack 丢消息：转 nack(requeue=false) 进 DLQ，保证每条分支都有 ack/nack
                log.error("超时关单MQ重投主队列失败，转nack进死信队列 bookingId={} roomId={} retry={} maxRetries={}：{}",
                        bookingId, roomId, retryCount, maxRetries, publishEx.toString());
                channel.basicNack(deliveryTag, false, false);
                return;
            }
            channel.basicAck(deliveryTag, false);
            return;
        }
        log.error("超时关单MQ消费失败达到重试上限，nack进死信队列 bookingId={} roomId={} retry={} maxRetries={} reason={}：{}",
                bookingId, roomId, retryCount, maxRetries, reason, ex.toString());
        channel.basicNack(deliveryTag, false, false);
    }

    private static String resolveMessageId(String headerMessageId, Long bookingId) {
        if (headerMessageId != null && !headerMessageId.isBlank()) {
            return headerMessageId;
        }
        return bookingId == null ? null : String.valueOf(bookingId);
    }

    private static int retryCountOf(MessageProperties props) {
        Object raw = props.getHeader(RETRY_HEADER);
        if (raw instanceof Number number) {
            return number.intValue();
        }
        return 0;
    }
}
