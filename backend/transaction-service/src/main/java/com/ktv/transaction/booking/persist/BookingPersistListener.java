package com.ktv.transaction.booking.persist;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.config.BookingPersistMqConfig;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * V4 落库 MQ 消费者：MQ 边界负责解析、手动 ack、重试与 DLQ；业务编排在 {@link BookingPersistService}。
 *
 * <p>只有 {@code booking.persist.mq.enabled=true} 才注册监听器；手动 ack（prefetch=1）每条分支必须 ack/nack：
 * <ul>
 *   <li>解析失败 / id 为空：直接 nack(false) 进 DLQ（不重试）；</li>
 *   <li>成功：basicAck；</li>
 *   <li>BizException（真冲突 40901 / Guard 缺失 40401 等确定性业务失败）：markFailed + releaseAfterFailure + ack（不重试、不进 DLQ）；</li>
 *   <li>系统异常：retry &lt; max-retries 时带 {@code x-persist-retry=retry+1} 重投主队列并 ack 原消息；
 *       达到上限或重投失败：markFailed(50001) + releaseAfterFailure + nack(false) 进 DLQ。</li>
 * </ul>
 * 重试上限默认 3：总尝试次数 = 1 次首投 + 最多 3 次重试（共 4 次）。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "booking.persist.mq", name = "enabled", havingValue = "true")
public class BookingPersistListener {

    /** 重试次数消息头：首投无此头视为 0，每次重投 +1 */
    public static final String RETRY_HEADER = "x-persist-retry";
    private static final String SYSTEM_BUSY_MESSAGE = "系统繁忙，请稍后重试";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final BookingPersistService bookingPersistService;
    private final ReservationStatusStore reservationStatusStore;
    private final BookingGateway bookingGateway;
    private final int maxRetries;

    public BookingPersistListener(BookingPersistService bookingPersistService,
                                  ReservationStatusStore reservationStatusStore,
                                  BookingGateway bookingGateway,
                                  @Value("${booking.persist.mq.max-retries:3}") int maxRetries) {
        this.bookingPersistService = bookingPersistService;
        this.reservationStatusStore = reservationStatusStore;
        this.bookingGateway = bookingGateway;
        this.maxRetries = maxRetries;
    }

    @RabbitListener(queues = BookingPersistMqConfig.MAIN_QUEUE)
    public void onMessage(Message amqpMessage, Channel channel) throws IOException {
        MessageProperties props = amqpMessage.getMessageProperties();
        long deliveryTag = props.getDeliveryTag();
        int retry = retryCountOf(props);

        // 1、解析失败/缺少 bookingId：直接 nack(false) 进 DLQ，不重试
        PersistMessage message;
        try {
            String body = new String(amqpMessage.getBody(), StandardCharsets.UTF_8);
            message = JSON.readValue(body, PersistMessage.class);
        } catch (Exception ex) {
            log.error("V4落库MQ消息解析失败，直接nack进死信队列 retry={}：{}", retry, ex.toString());
            channel.basicNack(deliveryTag, false, false);
            return;
        }
        if (message == null || message.id() == null) {
            log.error("V4落库MQ消息缺少bookingId，直接nack进死信队列 retry={}", retry);
            channel.basicNack(deliveryTag, false, false);
            return;
        }

        // 2、调业务编排：成功 ack
        try {
            bookingPersistService.persist(message);
            channel.basicAck(deliveryTag, false);
        } catch (BizException ex) {
            // 3、确定性业务失败（真冲突 40901 / Guard 缺失 40401 等）：标记 FAILED + 释放 hold + ack，不重试不进 DLQ
            String msg = ex.getMessage() == null ? ex.getResultCode().getMessage() : ex.getMessage();
            log.error("V4落库MQ消息业务失败，标记FAILED并释放hold bookingId={} roomId={} retry={} code={} message={}",
                    message.id(), message.roomId(), retry, ex.getResultCode().getCode(), msg);
            reservationStatusStore.markFailed(message.id(), message.customerId(), ex.getResultCode().getCode(), msg);
            bookingGateway.releaseAfterFailure(toBookingForRelease(message));
            channel.basicAck(deliveryTag, false);
        } catch (Exception ex) {
            // 4、未预期系统异常：未达上限带计数头重投主队列再 ack 原消息
            if (retry < maxRetries) {
                int nextRetry = retry + 1;
                try {
                    republishWithRetry(channel, amqpMessage, message, nextRetry);
                    log.warn("V4落库MQ消息系统异常，重投主队列 bookingId={} roomId={} retry={} nextRetry={} maxRetries={}：{}",
                            message.id(), message.roomId(), retry, nextRetry, maxRetries, ex.toString());
                    channel.basicAck(deliveryTag, false);
                    return;
                } catch (Exception publishEx) {
                    // 重投失败不能再 ack 丢消息：标记 FAILED(50001) + 释放 hold + nack(false) 进 DLQ
                    log.error("V4落库MQ消息重投失败，标记FAILED(50001)并nack进死信队列 bookingId={} roomId={} retry={}：{}",
                            message.id(), message.roomId(), retry, publishEx.toString());
                    failAndNack(channel, deliveryTag, message);
                    return;
                }
            }
            // 达到重试上限：标记 FAILED(50001) + 释放 hold + nack(false) 进 DLQ
            log.error("V4落库MQ消息系统异常达到重试上限，标记FAILED(50001)并nack进死信队列 bookingId={} roomId={} retry={} maxRetries={}：{}",
                    message.id(), message.roomId(), retry, maxRetries, ex.toString());
            failAndNack(channel, deliveryTag, message);
        }
    }

    private void failAndNack(Channel channel, long deliveryTag, PersistMessage message) throws IOException {
        reservationStatusStore.markFailed(message.id(), message.customerId(),
                ResultCode.SYSTEM_ERROR.getCode(), SYSTEM_BUSY_MESSAGE);
        bookingGateway.releaseAfterFailure(toBookingForRelease(message));
        channel.basicNack(deliveryTag, false, false);
    }

    private void republishWithRetry(Channel channel, Message amqpMessage, PersistMessage message, int nextRetry)
            throws IOException {
        Map<String, Object> headers = new HashMap<>();
        if (amqpMessage.getMessageProperties().getHeaders() != null) {
            headers.putAll(amqpMessage.getMessageProperties().getHeaders());
        }
        headers.put(RETRY_HEADER, nextRetry);
        String messageId = amqpMessage.getMessageProperties().getMessageId();
        if (messageId == null || messageId.isBlank()) {
            messageId = String.valueOf(message.id());
        }
        AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                .messageId(messageId)
                .deliveryMode(MessageDeliveryMode.toInt(MessageDeliveryMode.PERSISTENT))
                .contentType(MessageProperties.CONTENT_TYPE_JSON)
                .headers(headers)
                .build();
        channel.basicPublish("", BookingPersistMqConfig.MAIN_QUEUE, props, amqpMessage.getBody());
    }

    /** 供 releaseAfterFailure 使用：至少带 id/roomId/startTime。 */
    private static BookingDO toBookingForRelease(PersistMessage message) {
        return BookingDO.builder()
                .id(message.id())
                .roomId(message.roomId())
                .startTime(message.startTime())
                .endTime(message.endTime())
                .build();
    }

    private static int retryCountOf(MessageProperties props) {
        Object raw = props.getHeader(RETRY_HEADER);
        if (raw instanceof Number number) {
            return number.intValue();
        }
        return 0;
    }
}
