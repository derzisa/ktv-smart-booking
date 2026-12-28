package com.ktv.transaction.booking.timeout;

import com.ktv.transaction.booking.scheduler.BookingSchedulerTxService;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.config.BookingTimeoutMqConfig;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 消费者单测（不依赖 RabbitMQ）：手动 ack、去重先查后写、expire true/false 分支、
 * 异常重试上限与 DLQ nack、Redis 异常 fail-open。
 */
@DisplayName("TimeoutMessageListener")
class TimeoutMessageListenerTest {

    private static final String PAYLOAD = "{\"bookingId\":\"1001\",\"roomId\":\"2002\"}";
    private static final String DEDUP_KEY = "ktv:booking:timeout:dedup:1001";
    private static final int MAX_RETRIES = 3;

    private BookingSchedulerTxService bookingSchedulerTxService;
    private BookingGateway bookingGateway;
    private StringRedisTemplate stringRedisTemplate;
    private ValueOperations<String, String> valueOperations;
    private Channel channel;
    private TimeoutMessageListener listener;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        bookingSchedulerTxService = mock(BookingSchedulerTxService.class);
        bookingGateway = mock(BookingGateway.class);
        stringRedisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        channel = mock(Channel.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        listener = new TimeoutMessageListener(bookingSchedulerTxService, bookingGateway, stringRedisTemplate, MAX_RETRIES);
    }

    private static Message message(String payload, long deliveryTag, String messageId, Integer retry) {
        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(deliveryTag);
        if (messageId != null) {
            props.setMessageId(messageId);
        }
        if (retry != null) {
            props.setHeader(TimeoutMessageListener.RETRY_HEADER, retry);
        }
        return new Message(payload.getBytes(StandardCharsets.UTF_8), props);
    }

    @Test
    @DisplayName("成功 expire=true：调 onBookingExpired，处理后写 dedup，basicAck")
    void successAcksAndWritesDedupAfterProcessing() throws Exception {
        when(stringRedisTemplate.hasKey(DEDUP_KEY)).thenReturn(false);
        when(bookingSchedulerTxService.expire(1001L, 2002L)).thenReturn(true);

        listener.onMessage(message(PAYLOAD, 7L, "1001", null), channel);

        verify(bookingSchedulerTxService).expire(1001L, 2002L);
        verify(bookingGateway).onBookingExpired(2002L, 1001L);
        verify(valueOperations).setIfAbsent(DEDUP_KEY, "1", Duration.ofHours(24));
        verify(channel).basicAck(7L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
        verify(channel, never()).basicPublish(anyString(), anyString(), any(AMQP.BasicProperties.class), any(byte[].class));
    }

    @Test
    @DisplayName("重复消息：去重 key 已存在 → 跳过、不调 expire、不写 dedup、basicAck")
    void duplicateMessageSkipsAndAcks() throws Exception {
        when(stringRedisTemplate.hasKey(DEDUP_KEY)).thenReturn(true);

        listener.onMessage(message(PAYLOAD, 8L, "1001", null), channel);

        verifyNoInteractions(bookingSchedulerTxService, bookingGateway);
        verify(valueOperations, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
        verify(channel).basicAck(8L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    }

    @Test
    @DisplayName("expire=false：不调 onBookingExpired，仍写 dedup 并 basicAck")
    void notExpiredStillWritesDedupAndAcks() throws Exception {
        when(stringRedisTemplate.hasKey(DEDUP_KEY)).thenReturn(false);
        when(bookingSchedulerTxService.expire(1001L, 2002L)).thenReturn(false);

        listener.onMessage(message(PAYLOAD, 9L, "1001", null), channel);

        verify(bookingSchedulerTxService).expire(1001L, 2002L);
        verify(bookingGateway, never()).onBookingExpired(anyLong(), anyLong());
        verify(valueOperations).setIfAbsent(DEDUP_KEY, "1", Duration.ofHours(24));
        verify(channel).basicAck(9L, false);
    }

    @Test
    @DisplayName("处理异常未达上限：带 retry 头重投主队列 + ack 原消息，不写 dedup")
    void failureBelowLimitRepublishesAndAcks() throws Exception {
        when(stringRedisTemplate.hasKey(DEDUP_KEY)).thenReturn(false);
        when(bookingSchedulerTxService.expire(1001L, 2002L)).thenThrow(new IllegalStateException("db down"));

        listener.onMessage(message(PAYLOAD, 10L, "1001", null), channel);

        verify(bookingSchedulerTxService).expire(1001L, 2002L);
        verify(bookingGateway, never()).onBookingExpired(anyLong(), anyLong());
        verify(valueOperations, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));

        ArgumentCaptor<AMQP.BasicProperties> propsCaptor = ArgumentCaptor.forClass(AMQP.BasicProperties.class);
        ArgumentCaptor<byte[]> bodyCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(channel).basicPublish(eq(""), eq(BookingTimeoutMqConfig.MAIN_QUEUE),
                propsCaptor.capture(), bodyCaptor.capture());
        AMQP.BasicProperties published = propsCaptor.getValue();
        assertEquals("1001", published.getMessageId());
        assertEquals(Integer.valueOf(2), published.getDeliveryMode());
        assertEquals(1, ((Number) published.getHeaders().get(TimeoutMessageListener.RETRY_HEADER)).intValue());
        assertEquals(PAYLOAD, new String(bodyCaptor.getValue(), StandardCharsets.UTF_8));

        verify(channel).basicAck(10L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    }

    @Test
    @DisplayName("处理异常达到上限：basicNack(requeue=false) 进 DLQ，不重投不写 dedup")
    void failureAtLimitNacksToDlq() throws Exception {
        when(stringRedisTemplate.hasKey(DEDUP_KEY)).thenReturn(false);
        when(bookingSchedulerTxService.expire(1001L, 2002L)).thenThrow(new IllegalStateException("db down"));

        listener.onMessage(message(PAYLOAD, 11L, "1001", MAX_RETRIES), channel);

        verify(channel).basicNack(11L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(channel, never()).basicPublish(anyString(), anyString(), any(AMQP.BasicProperties.class), any(byte[].class));
        verify(valueOperations, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("onBookingExpired 抛异常：同样走重试分支，不写 dedup")
    void seatClearFailureAlsoRetries() throws Exception {
        when(stringRedisTemplate.hasKey(DEDUP_KEY)).thenReturn(false);
        when(bookingSchedulerTxService.expire(1001L, 2002L)).thenReturn(true);
        doThrow(new IllegalStateException("seat down")).when(bookingGateway).onBookingExpired(2002L, 1001L);

        listener.onMessage(message(PAYLOAD, 12L, "1001", 1), channel);

        ArgumentCaptor<AMQP.BasicProperties> propsCaptor = ArgumentCaptor.forClass(AMQP.BasicProperties.class);
        verify(channel).basicPublish(eq(""), eq(BookingTimeoutMqConfig.MAIN_QUEUE),
                propsCaptor.capture(), any(byte[].class));
        assertEquals(2, ((Number) propsCaptor.getValue().getHeaders()
                .get(TimeoutMessageListener.RETRY_HEADER)).intValue());
        verify(channel).basicAck(12L, false);
        verify(valueOperations, never()).setIfAbsent(anyString(), anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("Redis 异常：去重检查/登记失败 fail-open，仍处理并 ack")
    void redisFailureFailsOpen() throws Exception {
        when(stringRedisTemplate.hasKey(anyString())).thenThrow(new IllegalStateException("redis down"));
        when(valueOperations.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new IllegalStateException("redis down"));
        when(bookingSchedulerTxService.expire(1001L, 2002L)).thenReturn(true);

        assertDoesNotThrow(() -> listener.onMessage(message(PAYLOAD, 13L, "1001", null), channel));

        verify(bookingSchedulerTxService).expire(1001L, 2002L);
        verify(bookingGateway).onBookingExpired(2002L, 1001L);
        verify(channel).basicAck(13L, false);
    }

    @Test
    @DisplayName("messageId 缺失：回退用 bookingId 作为去重 key")
    void messageIdFallsBackToBookingId() throws Exception {
        when(stringRedisTemplate.hasKey(DEDUP_KEY)).thenReturn(false);
        when(bookingSchedulerTxService.expire(1001L, 2002L)).thenReturn(false);

        listener.onMessage(message(PAYLOAD, 14L, null, null), channel);

        verify(stringRedisTemplate).hasKey(DEDUP_KEY);
        verify(valueOperations).setIfAbsent(DEDUP_KEY, "1", Duration.ofHours(24));
        verify(channel).basicAck(14L, false);
    }

    @Test
    @DisplayName("消息解析失败：不调 expire/Redis，按重试计数重投主队列并 ack")
    void parseFailureRetries() throws Exception {
        listener.onMessage(message("not-json", 15L, "bad", null), channel);

        verifyNoInteractions(bookingSchedulerTxService, bookingGateway, valueOperations);
        ArgumentCaptor<AMQP.BasicProperties> propsCaptor = ArgumentCaptor.forClass(AMQP.BasicProperties.class);
        verify(channel).basicPublish(eq(""), eq(BookingTimeoutMqConfig.MAIN_QUEUE),
                propsCaptor.capture(), any(byte[].class));
        assertEquals(1, ((Number) propsCaptor.getValue().getHeaders()
                .get(TimeoutMessageListener.RETRY_HEADER)).intValue());
        verify(channel).basicAck(15L, false);
    }
}
