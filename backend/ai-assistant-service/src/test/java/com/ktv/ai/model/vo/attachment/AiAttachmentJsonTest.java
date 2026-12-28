package com.ktv.ai.model.vo.attachment;

import com.ktv.ai.model.vo.chat.AiChatResponse;
import com.ktv.common.config.JacksonConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 附件 JSON 契约测试：openapi v4.4.0 仅保留 4 种附件
 * （STORES / ROOMS / PACKAGES / BOOKINGS）；ID 字符串、金额整数分、LocalDateTime +08:00。
 */
@DisplayName("附件 JSON 契约（openapi v4.4.0 4 种）")
class AiAttachmentJsonTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(new JacksonConfig().ktvJacksonModule())
            .build();

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 25, 20, 0);
    private static final LocalDateTime END = START.plusMinutes(120);

    @Test
    @DisplayName("STORES：type/stores[id 字符串/openTime HH:mm:ss/status]/total/truncated/hint(null)")
    void storesAttachmentJson() {
        AiStoresAttachment attachment = AiStoresAttachment.of(List.of(new AiStoreItem(1001L, "西湖店", "杭州市",
                "西湖区", "文三路1号", "0571-88888888", LocalTime.of(10, 0), LocalTime.of(2, 0), "OPEN")),
                23, false, null);
        String json = mapper.writeValueAsString(attachment);
        Map<String, Object> root = mapper.readValue(json, Map.class);
        assertEquals("STORES", root.get("type"));
        assertEquals(23, root.get("total"));
        assertEquals(false, root.get("truncated"));
        assertNull(root.get("hint"));
        @SuppressWarnings("unchecked")
        Map<String, Object> store = ((List<Map<String, Object>>) root.get("stores")).get(0);
        assertEquals("1001", store.get("id"));
        assertEquals("西湖店", store.get("name"));
        assertEquals("10:00:00", store.get("openTime"));
        assertEquals("02:00:00", store.get("closeTime"));
        assertEquals("OPEN", store.get("status"));
        assertTrue(json.contains("\"id\":\"1001\""));
    }

    @Test
    @DisplayName("ROOMS：LIST 无 available；AVAILABILITY 带 startTime/endTime +08:00、available/reason、ID 字符串")
    void roomsAttachmentJson() {
        AiRoomsAttachment list = AiRoomsAttachment.list(1001L, "西湖店", LocalTime.of(10, 0), LocalTime.of(2, 0),
                List.of(new AiRoomItem(2001L, "V01", 3001L, "小包", 2, 4, "ENABLED", null, null)));
        Map<String, Object> listRoot = mapper.readValue(mapper.writeValueAsString(list), Map.class);
        assertEquals("ROOMS", listRoot.get("type"));
        assertEquals("LIST", listRoot.get("mode"));
        assertEquals("1001", listRoot.get("storeId"));
        assertEquals("西湖店", listRoot.get("storeName"));
        @SuppressWarnings("unchecked")
        Map<String, Object> room = ((List<Map<String, Object>>) listRoot.get("rooms")).get(0);
        assertEquals("2001", room.get("roomId"));
        assertEquals("3001", room.get("roomTypeId"));
        assertEquals(2, room.get("minCapacity"));
        assertEquals(4, room.get("maxCapacity"));
        assertNull(room.get("available"));
        assertNull(room.get("reason"));

        AiRoomsAttachment availability = AiRoomsAttachment.availability("西湖店", START, END, 120, 3, 1,
                List.of(new AiRoomItem(2001L, "V01", 3001L, "小包", 2, 4, "ENABLED", true, null),
                        new AiRoomItem(2002L, "V02", 3001L, "小包", 2, 4, "ENABLED", false, "OCCUPIED")));
        Map<String, Object> avRoot = mapper.readValue(mapper.writeValueAsString(availability), Map.class);
        assertEquals("AVAILABILITY", avRoot.get("mode"));
        assertEquals("2026-12-25T20:00:00+08:00", avRoot.get("startTime"));
        assertEquals("2026-12-25T22:00:00+08:00", avRoot.get("endTime"));
        assertEquals(120, avRoot.get("durationMinutes"));
        assertEquals(3, avRoot.get("totalRooms"));
        assertEquals(1, avRoot.get("availableCount"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rooms = (List<Map<String, Object>>) avRoot.get("rooms");
        assertEquals(true, rooms.get(0).get("available"));
        assertEquals(false, rooms.get(1).get("available"));
        assertEquals("OCCUPIED", rooms.get(1).get("reason"));
    }

    @Test
    @DisplayName("PACKAGES：priceAmount 为 JSON 整数分（非字符串）、id 字符串、roomTypeIds 字符串数组")
    void packagesAttachmentJson() {
        AiPackagesAttachment attachment = AiPackagesAttachment.of("西湖店", 1,
                List.of(new AiPackageItem(4001L, "2小时套餐", 5900L, 120, List.of("3001", "3002"))));
        String json = mapper.writeValueAsString(attachment);
        Map<String, Object> root = mapper.readValue(json, Map.class);
        assertEquals("PACKAGES", root.get("type"));
        assertEquals("西湖店", root.get("storeName"));
        assertEquals(1, root.get("total"));
        @SuppressWarnings("unchecked")
        Map<String, Object> pkg = ((List<Map<String, Object>>) root.get("packages")).get(0);
        assertEquals("4001", pkg.get("id"));
        assertEquals("2小时套餐", pkg.get("name"));
        assertInstanceOf(Number.class, pkg.get("priceAmount"));
        assertEquals(5900L, ((Number) pkg.get("priceAmount")).longValue());
        assertEquals(120, pkg.get("durationMinutes"));
        assertEquals(List.of("3001", "3002"), pkg.get("roomTypeIds"));
        assertTrue(json.contains("\"priceAmount\":5900"));
        assertFalse(json.contains("\"priceAmount\":\"5900\""));
    }

    @Test
    @DisplayName("BOOKINGS：bookingId 字符串、payableAmount 整数分、时间 +08:00、total 整数")
    void bookingsAttachmentJson() {
        AiBookingsAttachment attachment = AiBookingsAttachment.of(1,
                List.of(new AiBookingItem(9001L, "BK9001", "西湖店", "V01", "小包", "2小时套餐",
                        START, END, "PENDING_PAYMENT", "PENDING_PAYMENT", 12800L, START.minusDays(1))));
        String json = mapper.writeValueAsString(attachment);
        Map<String, Object> root = mapper.readValue(json, Map.class);
        assertEquals("BOOKINGS", root.get("type"));
        assertEquals(1, root.get("total"));
        @SuppressWarnings("unchecked")
        Map<String, Object> item = ((List<Map<String, Object>>) root.get("bookings")).get(0);
        assertEquals("9001", item.get("bookingId"));
        assertEquals("BK9001", item.get("bookingNo"));
        assertEquals("2026-12-25T20:00:00+08:00", item.get("startTime"));
        assertEquals("2026-12-25T22:00:00+08:00", item.get("endTime"));
        assertInstanceOf(Number.class, item.get("payableAmount"));
        assertEquals(12800L, ((Number) item.get("payableAmount")).longValue());
        assertEquals("2026-12-24T20:00:00+08:00", item.get("expiresAt"));
        assertTrue(json.contains("\"bookingId\":\"9001\""));
        assertTrue(json.contains("\"payableAmount\":12800"));
    }

    @Test
    @DisplayName("AiChatResponse.attachments：可为 null 或数组，与 proposal 互不影响")
    void chatResponseAttachmentsJson() {
        AiStoresAttachment stores = AiStoresAttachment.single(new AiStoreItem(1001L, "西湖店", null, null,
                null, null, null, null, "OPEN"));
        String withAttachments = mapper.writeValueAsString(
                new AiChatResponse("sess-1", "回复", null, List.of(stores)));
        Map<String, Object> root = mapper.readValue(withAttachments, Map.class);
        assertTrue(root.containsKey("attachments"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> list = (List<Map<String, Object>>) root.get("attachments");
        assertEquals(1, list.size());
        assertEquals("STORES", list.get(0).get("type"));
        assertNull(root.get("proposal"));

        String withoutAttachments = mapper.writeValueAsString(new AiChatResponse("sess-2", "回复", null));
        Map<String, Object> nullRoot = mapper.readValue(withoutAttachments, Map.class);
        assertTrue(nullRoot.containsKey("attachments"));
        assertNull(nullRoot.get("attachments"));
    }
}
