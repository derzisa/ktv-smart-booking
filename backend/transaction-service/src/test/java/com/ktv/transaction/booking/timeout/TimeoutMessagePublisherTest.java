package com.ktv.transaction.booking.timeout;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.ktv.transaction.booking.record.TimeoutMessage;
import com.ktv.transaction.config.BookingTimeoutMqConfig;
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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 发布器单测（不依赖 RabbitMQ）：开关关闭 no-op；开启设置 messageId/persistent/contentType；
 * confirm nack / returns / 发布异常均只记 ERROR 且不外抛。
 */
@DisplayName("TimeoutMessagePublisher")
class TimeoutMessagePublisherTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static ListAppender<ILoggingEvent> attachLog() {
        Logger logger = (Logger) LoggerFactory.getLogger(TimeoutMessagePublisher.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        return appender;
    }

    private static void detachLog(ListAppender<ILoggingEvent> appender) {
        Logger logger = (Logger) LoggerFactory.getLogger(TimeoutMessagePublisher.class);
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
    @DisplayName("开关关闭：publish 为 no-op，不触碰 RabbitTemplate")
    void disabledDoesNothing() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        TimeoutMessagePublisher publisher = new TimeoutMessagePublisher(rabbitTemplate, false);

        publisher.publish(1001L, 2002L);

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    @DisplayName("开关开启：发固定 exchange/routing，messageId=bookingId、persistent、application/json")
    void enabledSendsReliableJsonMessage() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        TimeoutMessagePublisher publisher = new TimeoutMessagePublisher(rabbitTemplate, true);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            publisher.publish(1001L, 2002L);

            ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<MessagePostProcessor> mpp = ArgumentCaptor.forClass(MessagePostProcessor.class);
            ArgumentCaptor<CorrelationData> correlation = ArgumentCaptor.forClass(CorrelationData.class);
            verify(rabbitTemplate).convertAndSend(eq(BookingTimeoutMqConfig.EXCHANGE),
                    eq(BookingTimeoutMqConfig.ROUTING_DELAY), payload.capture(), mpp.capture(), correlation.capture());

            String json = payload.getValue();
            assertTrue(json.contains("\"bookingId\":\"1001\""), json);
            assertTrue(json.contains("\"roomId\":\"2002\""), json);
            assertEquals(new TimeoutMessage(1001L, 2002L), JSON.readValue(json, TimeoutMessage.class));

            Message raw = new Message("x".getBytes(StandardCharsets.UTF_8), new MessageProperties());
            Message processed = mpp.getValue().postProcessMessage(raw);
            assertEquals("1001", processed.getMessageProperties().getMessageId());
            assertEquals(MessageDeliveryMode.PERSISTENT, processed.getMessageProperties().getDeliveryMode());
            assertEquals(MessageProperties.CONTENT_TYPE_JSON, processed.getMessageProperties().getContentType());
            assertEquals("1001", correlation.getValue().getId());

            // confirm ack：记 INFO 日志
            correlation.getValue().getFuture().complete(new CorrelationData.Confirm(true, null));
            assertTrue(hasLog(appender, Level.INFO, "已确认(ack)", "bookingId=1001", "messageId=1001"));
        } finally {
            detachLog(appender);
        }
    }

    @Test
    @DisplayName("confirm nack：记 ERROR 日志，不外抛")
    void confirmNackLogsError() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        TimeoutMessagePublisher publisher = new TimeoutMessagePublisher(rabbitTemplate, true);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            publisher.publish(1001L, 2002L);
            ArgumentCaptor<CorrelationData> correlation = ArgumentCaptor.forClass(CorrelationData.class);
            verify(rabbitTemplate).convertAndSend(eq(BookingTimeoutMqConfig.EXCHANGE),
                    eq(BookingTimeoutMqConfig.ROUTING_DELAY), anyString(), any(MessagePostProcessor.class),
                    correlation.capture());

            correlation.getValue().getFuture().complete(new CorrelationData.Confirm(false, "broker nack"));

            assertTrue(hasLog(appender, Level.ERROR, "nack", "bookingId=1001", "messageId=1001", "broker nack"));
        } finally {
            detachLog(appender);
        }
    }

    @Test
    @DisplayName("returns 回调：不可路由消息记 ERROR 日志")
    void returnedMessageLogsError() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        ArgumentCaptor<RabbitTemplate.ReturnsCallback> returns = ArgumentCaptor.forClass(RabbitTemplate.ReturnsCallback.class);
        new TimeoutMessagePublisher(rabbitTemplate, true);
        verify(rabbitTemplate).setReturnsCallback(returns.capture());

        MessageProperties props = new MessageProperties();
        props.setMessageId("1001");
        Message message = new Message("x".getBytes(StandardCharsets.UTF_8), props);
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            returns.getValue().returnedMessage(new ReturnedMessage(message, 312, "NO_ROUTE",
                    BookingTimeoutMqConfig.EXCHANGE, BookingTimeoutMqConfig.ROUTING_DELAY));

            assertTrue(hasLog(appender, Level.ERROR, "不可路由", "NO_ROUTE", "messageId=1001"));
        } finally {
            detachLog(appender);
        }
    }

    @Test
    @DisplayName("发布异常：只记 ERROR，不向调用方抛出")
    void publishExceptionIsSwallowedAndLogged() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        TimeoutMessagePublisher publisher = new TimeoutMessagePublisher(rabbitTemplate, true);
        doThrow(new AmqpException("broker down")).when(rabbitTemplate).convertAndSend(anyString(), anyString(),
                any(), any(MessagePostProcessor.class), any(CorrelationData.class));
        ListAppender<ILoggingEvent> appender = attachLog();
        try {
            assertDoesNotThrow(() -> publisher.publish(1001L, 2002L));

            assertTrue(hasLog(appender, Level.ERROR, "发布异常", "bookingId=1001", "broker down"));
        } finally {
            detachLog(appender);
        }
    }
}
