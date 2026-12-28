package com.ktv.transaction.booking.persist;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.config.BookingPersistMqConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 发布器单测（不依赖 RabbitMQ）：mode=sync 或 mq.enabled=false 不发送；
 * 两者都开时短等 confirm 500ms 返回 ACKED / FAILED / UNKNOWN；nack/returns/异常只记日志不外抛。
 */
@DisplayName("BookingPersistPublisher publishAndAwait")
class BookingPersistPublisherTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static PersistMessage message() {
        return new PersistMessage(
                1234567890123456789L,
                "BK202612190001",
                987654321098765432L,
                111111111111111111L,
                "KTV测试店",
                222222222222222222L,
                "A包厢",
                333333333333333333L,
                "大包",
                444444444444444444L,
                "欢唱套餐",
                12800L,
                120,
                LocalDateTime.of(2026, 12, 19, 20, 0, 0),
                LocalDateTime.of(2026, 12, 19, 22, 0, 0),
                "PENDING_PAYMENT",
                LocalDateTime.of(2026, 12, 19, 20, 15, 30));
    }

    private static ListAppender<ILoggingEvent> attachLog() {
        Logger logger = (Logger) LoggerFactory.getLogger(BookingPersistPublisher.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private static void detachLog(ListAppender<ILoggingEvent> appender) {
        Logger logger = (Logger) LoggerFactory.getLogger(BookingPersistPublisher.class);
        logger.detachAppender(appender);
    }

    private static boolean hasLog(ListAppender<ILoggingEvent> appender, Level level, String... fragments) {
        return appender.list.stream().anyMatch(event -> {
            if (level != null && event.getLevel() != level) {
                return false;
            }
            String message = event.getFormattedMessage();
            for (String fragment : fragments) {
                if (!message.contains(fragment)) {
                    return false;
                }
            }
            return true;
        });
    }

    @Test
    @DisplayName("mode=sync：no-op 返回 FAILED，不触碰 RabbitTemplate")
    void syncModeDoesNothing() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        BookingPersistPublisher publisher = new BookingPersistPublisher(rabbitTemplate, "sync", true);

        assertEquals(PersistPublishResult.FAILED, publisher.publishAndAwait(message()));
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    @DisplayName("mode=async 但 mq.enabled=false：no-op 返回 FAILED，不触碰 RabbitTemplate")
    void mqDisabledDoesNothing() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        BookingPersistPublisher publisher = new BookingPersistPublisher(rabbitTemplate, "async", false);

        assertEquals(PersistPublishResult.FAILED, publisher.publishAndAwait(message()));
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    @DisplayName("async+enabled：发送正确并短等 confirm=ack → ACKED")
    void ackReturnsAcked() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        BookingPersistPublisher publisher = new BookingPersistPublisher(rabbitTemplate, "async", true);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            PersistMessage message = message();
            PersistPublishResult result = publisher.publishAndAwait(message);

            assertEquals(PersistPublishResult.ACKED, result);
            ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<MessagePostProcessor> mpp = ArgumentCaptor.forClass(MessagePostProcessor.class);
            ArgumentCaptor<CorrelationData> correlation = ArgumentCaptor.forClass(CorrelationData.class);
            verify(rabbitTemplate).convertAndSend(eq(BookingPersistMqConfig.EXCHANGE),
                    eq(BookingPersistMqConfig.ROUTING_MAIN), payload.capture(), mpp.capture(), correlation.capture());

            assertEquals(message, JSON.readValue(payload.getValue(), PersistMessage.class));
            Message raw = new Message("x".getBytes(StandardCharsets.UTF_8), new MessageProperties());
            Message processed = mpp.getValue().postProcessMessage(raw);
            assertEquals("1234567890123456789", processed.getMessageProperties().getMessageId());
            assertEquals(MessageDeliveryMode.PERSISTENT, processed.getMessageProperties().getDeliveryMode());
            assertEquals(MessageProperties.CONTENT_TYPE_JSON, processed.getMessageProperties().getContentType());
            assertEquals("1234567890123456789", correlation.getValue().getId());
            assertTrue(hasLog(appender, Level.INFO, "已确认(ack)", "bookingId=1234567890123456789"));
        } finally {
            detachLog(appender);
        }
    }

    @Test
    @DisplayName("broker nack：返回 FAILED，记 ERROR 日志")
    void nackReturnsFailed() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "broker nack"));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        BookingPersistPublisher publisher = new BookingPersistPublisher(rabbitTemplate, "async", true);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            assertEquals(PersistPublishResult.FAILED, publisher.publishAndAwait(message()));
            assertTrue(hasLog(appender, Level.ERROR, "nack", "bookingId=1234567890123456789", "broker nack"));
        } finally {
            detachLog(appender);
        }
    }

    @Test
    @DisplayName("confirm 超时（500ms）：返回 UNKNOWN，不抛异常")
    void confirmTimeoutReturnsUnknown() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        BookingPersistPublisher publisher = new BookingPersistPublisher(rabbitTemplate, "async", true);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            PersistPublishResult result = publisher.publishAndAwait(message());

            assertEquals(PersistPublishResult.UNKNOWN, result);
            assertTrue(hasLog(appender, Level.WARN, "确认超时", "按UNKNOWN走轮询"));
        } finally {
            detachLog(appender);
        }
    }

    @Test
    @DisplayName("confirm future 异常（结果不明）：返回 UNKNOWN")
    void confirmFutureExceptionReturnsUnknown() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().completeExceptionally(new IllegalStateException("future broken"));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        BookingPersistPublisher publisher = new BookingPersistPublisher(rabbitTemplate, "async", true);

        assertEquals(PersistPublishResult.UNKNOWN, publisher.publishAndAwait(message()));
    }

    @Test
    @DisplayName("同步发送异常：返回 FAILED，只记 ERROR 不外抛")
    void sendExceptionReturnsFailed() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        doThrow(new AmqpException("broker down")).when(rabbitTemplate).convertAndSend(anyString(), anyString(),
                any(), any(MessagePostProcessor.class), any(CorrelationData.class));
        BookingPersistPublisher publisher = new BookingPersistPublisher(rabbitTemplate, "async", true);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            assertEquals(PersistPublishResult.FAILED, publisher.publishAndAwait(message()));
            assertTrue(hasLog(appender, Level.ERROR, "发布异常", "bookingId=1234567890123456789", "broker down"));
        } finally {
            detachLog(appender);
        }
    }

    @Test
    @DisplayName("returns 回调：不可路由消息记 ERROR 日志")
    void returnedMessageLogsError() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        ArgumentCaptor<RabbitTemplate.ReturnsCallback> returns =
                ArgumentCaptor.forClass(RabbitTemplate.ReturnsCallback.class);
        new BookingPersistPublisher(rabbitTemplate, "async", true);
        verify(rabbitTemplate).setReturnsCallback(returns.capture());

        MessageProperties props = new MessageProperties();
        props.setMessageId("1234567890123456789");
        Message message = new Message("x".getBytes(StandardCharsets.UTF_8), props);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            returns.getValue().returnedMessage(new ReturnedMessage(message, 312, "NO_ROUTE",
                    BookingPersistMqConfig.EXCHANGE, BookingPersistMqConfig.ROUTING_MAIN));

            assertTrue(hasLog(appender, Level.ERROR, "不可路由", "NO_ROUTE", "messageId=1234567890123456789"));
        } finally {
            detachLog(appender);
        }
    }
}
