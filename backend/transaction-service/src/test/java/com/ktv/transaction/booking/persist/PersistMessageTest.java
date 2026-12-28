package com.ktv.transaction.booking.persist;

import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.record.PersistMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PersistMessage JSON 往返单测：Long 字符串化、LocalDateTime 固定格式且可完整往返。
 */
@DisplayName("PersistMessage JSON 往返")
class PersistMessageTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static PersistMessage sample(LocalDateTime expiresAt) {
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
                expiresAt);
    }

    @Test
    @DisplayName("全字段 JSON 往返一致：Long 为字符串，LocalDateTime 固定 yyyy-MM-dd'T'HH:mm:ss")
    void roundTripWithAllFields() {
        PersistMessage message = sample(LocalDateTime.of(2026, 12, 19, 20, 15, 30));

        String json = JSON.writeValueAsString(message);

        assertTrue(json.contains("\"id\":\"1234567890123456789\""), json);
        assertTrue(json.contains("\"bookingNo\":\"BK202612190001\""), json);
        assertTrue(json.contains("\"customerId\":\"987654321098765432\""), json);
        assertTrue(json.contains("\"storeId\":\"111111111111111111\""), json);
        assertTrue(json.contains("\"roomId\":\"222222222222222222\""), json);
        assertTrue(json.contains("\"roomTypeId\":\"333333333333333333\""), json);
        assertTrue(json.contains("\"setMealId\":\"444444444444444444\""), json);
        assertTrue(json.contains("\"packagePrice\":\"12800\""), json);
        assertTrue(json.contains("\"durationMinutes\":120"), json);
        assertTrue(json.contains("\"startTime\":\"2026-12-19T20:00:00\""), json);
        assertTrue(json.contains("\"endTime\":\"2026-12-19T22:00:00\""), json);
        assertTrue(json.contains("\"expiresAt\":\"2026-12-19T20:15:30\""), json);

        PersistMessage parsed = JSON.readValue(json, PersistMessage.class);
        assertEquals(message, parsed);
        assertEquals(message.id(), parsed.id());
        assertEquals(message.customerId(), parsed.customerId());
        assertEquals(message.storeId(), parsed.storeId());
        assertEquals(message.roomId(), parsed.roomId());
        assertEquals(message.roomTypeId(), parsed.roomTypeId());
        assertEquals(message.setMealId(), parsed.setMealId());
        assertEquals(message.packagePrice(), parsed.packagePrice());
        assertEquals(message.startTime(), parsed.startTime());
        assertEquals(message.endTime(), parsed.endTime());
        assertEquals(message.expiresAt(), parsed.expiresAt());
        assertEquals(message.bookingStatus(), parsed.bookingStatus());
    }

    @Test
    @DisplayName("expiresAt 为 null 时也可往返")
    void roundTripWithNullExpiresAt() {
        PersistMessage message = sample(null);

        String json = JSON.writeValueAsString(message);

        assertTrue(json.contains("\"expiresAt\":null"), json);
        assertEquals(message, JSON.readValue(json, PersistMessage.class));
    }

    @Test
    @DisplayName("from(BookingDO)/toBookingDO：全量快照字段一一对应往返")
    void fromAndToBookingDoRoundTrip() {
        PersistMessage message = sample(LocalDateTime.of(2026, 12, 19, 20, 15, 30));
        BookingDO booking = message.toBookingDO();

        assertEquals(1234567890123456789L, booking.getId());
        assertEquals("BK202612190001", booking.getBookingNo());
        assertEquals(987654321098765432L, booking.getCustomerId());
        assertEquals(111111111111111111L, booking.getStoreId());
        assertEquals("KTV测试店", booking.getStoreName());
        assertEquals(222222222222222222L, booking.getRoomId());
        assertEquals("A包厢", booking.getRoomName());
        assertEquals(333333333333333333L, booking.getRoomTypeId());
        assertEquals("大包", booking.getRoomTypeName());
        assertEquals(444444444444444444L, booking.getSetMealId());
        assertEquals("欢唱套餐", booking.getSetMealName());
        assertEquals(12800L, booking.getPackagePrice());
        assertEquals(120, booking.getDurationMinutes());
        assertEquals(message.startTime(), booking.getStartTime());
        assertEquals(message.endTime(), booking.getEndTime());
        assertEquals("PENDING_PAYMENT", booking.getBookingStatus());
        assertEquals(message.expiresAt(), booking.getExpiresAt());
        assertEquals(message, PersistMessage.from(booking));
    }
}
