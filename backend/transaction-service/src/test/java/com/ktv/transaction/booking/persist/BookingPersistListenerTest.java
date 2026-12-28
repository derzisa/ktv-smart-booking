package com.ktv.transaction.booking.persist;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.config.BookingPersistMqConfig;
import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
 * 消费者 MQ 边界单测：解析失败 nack(false)、成功 ack、BizException → markFailed+release+ack、
 * 系统异常未达上限重投+ack、达到上限 markFailed(50001)+release+nack(false)、重投失败 fallback、x-persist-retry 计数。
 */
@DisplayName("BookingPersistListener")
class BookingPersistListenerTest {

    private static final long BOOKING_ID = 1001L;
    private static final long ROOM_ID = 2002L;
    private static final long CUSTOMER_ID = 7001L;
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 20, 20, 0, 0);
    private static final LocalDateTime END = LocalDateTime.of(2026, 12, 20, 22, 0, 0);
    private static final int MAX_RETRIES = 3;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private BookingPersistService bookingPersistService;
    private ReservationStatusStore reservationStatusStore;
    private BookingGateway bookingGateway;
    private Channel channel;
    private BookingPersistListener listener;

    @BeforeEach
    void setUp() {
        bookingPersistService = mock(BookingPersistService.class);
        reservationStatusStore = mock(ReservationStatusStore.class);
        bookingGateway = mock(BookingGateway.class);
        channel = mock(Channel.class);
        listener = new BookingPersistListener(bookingPersistService, reservationStatusStore, bookingGateway, MAX_RETRIES);
    }

    private static PersistMessage persistMessage() {
        return new PersistMessage(
                BOOKING_ID,
                "BK202612190001",
                CUSTOMER_ID,
                1111L,
                "KTV测试店",
                ROOM_ID,
                "A包厢",
                3333L,
                "大包",
                4444L,
                "欢唱套餐",
                12800L,
                120,
                START,
                END,
                "PENDING_PAYMENT",
                LocalDateTime.of(2026, 12, 19, 20, 15, 30));
    }

    private static Message amqpMessage(String payload, long deliveryTag, Integer retry) {
        MessageProperties props = new MessageProperties();
        props.setDeliveryTag(deliveryTag);
        props.setMessageId(String.valueOf(BOOKING_ID));
        if (retry != null) {
            props.setHeader(BookingPersistListener.RETRY_HEADER, retry);
        }
        return new Message(payload.getBytes(StandardCharsets.UTF_8), props);
    }

    private static String validPayload() {
        return JSON.writeValueAsString(persistMessage());
    }

    @Test
    @DisplayName("成功：调 persist 后 basicAck")
    void successAcks() throws Exception {
        listener.onMessage(amqpMessage(validPayload(), 7L, null), channel);

        verify(bookingPersistService).persist(any(PersistMessage.class));
        verify(channel).basicAck(7L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
        verifyNoInteractions(reservationStatusStore, bookingGateway);
    }

    @Test
    @DisplayName("解析失败：直接 basicNack(false) 进 DLQ，不调业务/不重试")
    void parseFailureNacksToDlq() throws Exception {
        listener.onMessage(amqpMessage("not-json", 8L, null), channel);

        verify(channel).basicNack(8L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(channel, never()).basicPublish(anyString(), anyString(), any(AMQP.BasicProperties.class), any(byte[].class));
        verifyNoInteractions(bookingPersistService, reservationStatusStore, bookingGateway);
    }

    @Test
    @DisplayName("缺少 bookingId：直接 basicNack(false) 进 DLQ")
    void missingBookingIdNacksToDlq() throws Exception {
        String payload = "{\"bookingId\":null,\"roomId\":\"2002\"}";

        listener.onMessage(amqpMessage(payload, 9L, null), channel);

        verify(channel).basicNack(9L, false, false);
        verifyNoInteractions(bookingPersistService, reservationStatusStore, bookingGateway);
    }

    @Test
    @DisplayName("BizException(40901)：markFailed + releaseAfterFailure + basicAck，不重试不进 DLQ")
    void bizExceptionMarksFailedReleasesAndAcks() throws Exception {
        doThrow(new BizException(ResultCode.BOOKING_TIME_CONFLICT))
                .when(bookingPersistService).persist(any());

        listener.onMessage(amqpMessage(validPayload(), 10L, null), channel);

        verify(reservationStatusStore).markFailed(eq(BOOKING_ID), eq(CUSTOMER_ID), eq(40901), anyString());
        ArgumentCaptor<BookingDO> released = ArgumentCaptor.forClass(BookingDO.class);
        verify(bookingGateway).releaseAfterFailure(released.capture());
        assertEquals(BOOKING_ID, released.getValue().getId());
        assertEquals(ROOM_ID, released.getValue().getRoomId());
        assertEquals(START, released.getValue().getStartTime());
        verify(channel).basicAck(10L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
        verify(channel, never()).basicPublish(anyString(), anyString(), any(AMQP.BasicProperties.class), any(byte[].class));
    }

    @Test
    @DisplayName("系统异常未达上限：带 x-persist-retry=1 重投主队列 + ack 原消息")
    void systemExceptionBelowLimitRepublishesAndAcks() throws Exception {
        doThrow(new IllegalStateException("db down")).when(bookingPersistService).persist(any());
        String payload = validPayload();

        listener.onMessage(amqpMessage(payload, 11L, null), channel);

        ArgumentCaptor<AMQP.BasicProperties> props = ArgumentCaptor.forClass(AMQP.BasicProperties.class);
        ArgumentCaptor<byte[]> body = ArgumentCaptor.forClass(byte[].class);
        verify(channel).basicPublish(eq(""), eq(BookingPersistMqConfig.MAIN_QUEUE), props.capture(), body.capture());
        assertEquals("1001", props.getValue().getMessageId());
        assertEquals(Integer.valueOf(2), props.getValue().getDeliveryMode());
        assertEquals(1, ((Number) props.getValue().getHeaders()
                .get(BookingPersistListener.RETRY_HEADER)).intValue());
        assertEquals(payload, new String(body.getValue(), StandardCharsets.UTF_8));
        verify(channel).basicAck(11L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
        verifyNoInteractions(reservationStatusStore, bookingGateway);
    }

    @Test
    @DisplayName("x-persist-retry 计数：已有 retry=2 时重投带 retry=3")
    void retryCounterIncrementsFromHeader() throws Exception {
        doThrow(new IllegalStateException("db down")).when(bookingPersistService).persist(any());

        listener.onMessage(amqpMessage(validPayload(), 12L, 2), channel);

        ArgumentCaptor<AMQP.BasicProperties> props = ArgumentCaptor.forClass(AMQP.BasicProperties.class);
        verify(channel).basicPublish(eq(""), eq(BookingPersistMqConfig.MAIN_QUEUE), props.capture(), any(byte[].class));
        assertEquals(3, ((Number) props.getValue().getHeaders()
                .get(BookingPersistListener.RETRY_HEADER)).intValue());
        verify(channel).basicAck(12L, false);
    }

    @Test
    @DisplayName("系统异常达到上限（retry=3）：markFailed(50001) + release + nack(false) 进 DLQ")
    void systemExceptionAtLimitMarksFailedReleasesAndNacks() throws Exception {
        doThrow(new IllegalStateException("db down")).when(bookingPersistService).persist(any());

        listener.onMessage(amqpMessage(validPayload(), 13L, MAX_RETRIES), channel);

        verify(reservationStatusStore).markFailed(BOOKING_ID, CUSTOMER_ID, 50001, "系统繁忙，请稍后重试");
        verify(bookingGateway).releaseAfterFailure(any(BookingDO.class));
        verify(channel).basicNack(13L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(channel, never()).basicPublish(anyString(), anyString(), any(AMQP.BasicProperties.class), any(byte[].class));
    }

    @Test
    @DisplayName("重投失败 fallback：markFailed(50001) + release + nack(false) 进 DLQ，不 ack")
    void republishFailureFallsBackToFailAndNack() throws Exception {
        doThrow(new IllegalStateException("db down")).when(bookingPersistService).persist(any());
        doThrow(new IOException("publish down")).when(channel)
                .basicPublish(anyString(), anyString(), any(AMQP.BasicProperties.class), any(byte[].class));

        listener.onMessage(amqpMessage(validPayload(), 14L, null), channel);

        verify(reservationStatusStore).markFailed(BOOKING_ID, CUSTOMER_ID, 50001, "系统繁忙，请稍后重试");
        verify(bookingGateway).releaseAfterFailure(any(BookingDO.class));
        verify(channel).basicNack(14L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }
}
