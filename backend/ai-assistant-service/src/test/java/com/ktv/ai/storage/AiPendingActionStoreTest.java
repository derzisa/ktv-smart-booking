package com.ktv.ai.storage;

import com.ktv.ai.model.record.storage.PendingAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AiPendingActionStore 单测：key/TTL 300s/JSON 字段、get/consume（GETDEL）语义、损坏/缺失 null、Redis 异常不吞。
 */
@DisplayName("AiPendingActionStore 确认 pending 存储")
class AiPendingActionStoreTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 23, 20, 0);
    private static final LocalDateTime EXPIRES = LocalDateTime.of(2026, 12, 22, 2, 30, 0);

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private AiPendingActionStore store;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        store = new AiPendingActionStore(redisTemplate);
    }

    @Test
    @DisplayName("常量：key=ktv:ai:confirm:{token}，TTL=300s")
    void constants() {
        assertEquals("ktv:ai:confirm:", AiPendingActionStore.KEY_PREFIX);
        assertEquals("ktv:ai:confirm:tok-1", AiPendingActionStore.key("tok-1"));
        assertEquals(Duration.ofSeconds(300), AiPendingActionStore.TTL);
    }

    @Test
    @DisplayName("save(BOOK)：写 JSON（type/customerId/roomId/setMealId/startTime/quotedAmount/expiresAt）并设置 300s TTL")
    void saveBookWritesJsonWithTtl() {
        store.save("tok-1", PendingAction.book(
                7001L, 2001L, 4001L, START, 12800L, EXPIRES));

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("ktv:ai:confirm:tok-1"), jsonCaptor.capture(), eq(Duration.ofSeconds(300)));
        String json = jsonCaptor.getValue();
        assertTrue(json.contains("\"type\":\"BOOK\""));
        assertTrue(json.contains("\"customerId\":\"7001\""));
        assertTrue(json.contains("\"roomId\":\"2001\""));
        assertTrue(json.contains("\"setMealId\":\"4001\""));

        PendingAction parsed = JSON.readValue(json, PendingAction.class);
        assertEquals("BOOK", parsed.type());
        assertEquals(7001L, parsed.customerId());
        assertEquals(2001L, parsed.roomId());
        assertEquals(4001L, parsed.setMealId());
        assertEquals(START, parsed.startTime());
        assertEquals(12800L, parsed.quotedAmount());
        assertEquals(EXPIRES, parsed.expiresAt());
    }

    @Test
    @DisplayName("save(CANCEL)：写 JSON（type/customerId/bookingId/bookingNo/expiresAt）")
    void saveCancelWritesJson() {
        store.save("tok-2", PendingAction.cancel(7001L, 9001L, "BK9001", EXPIRES));

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("ktv:ai:confirm:tok-2"), jsonCaptor.capture(), eq(Duration.ofSeconds(300)));
        PendingAction parsed =
                JSON.readValue(jsonCaptor.getValue(), PendingAction.class);
        assertEquals("CANCEL", parsed.type());
        assertEquals(7001L, parsed.customerId());
        assertEquals(9001L, parsed.bookingId());
        assertEquals("BK9001", parsed.bookingNo());
        assertEquals(EXPIRES, parsed.expiresAt());
    }

    @Test
    @DisplayName("get：读取并解析；缺失/空白/损坏返回 null；不调用 getAndDelete")
    void getParsesOrReturnsNull() {
        String json = JSON.writeValueAsString(PendingAction.book(
                7001L, 2001L, 4001L, START, 12800L, EXPIRES));
        when(valueOps.get("ktv:ai:confirm:tok-1")).thenReturn(json);

        PendingAction parsed = store.get("tok-1");
        assertNotNull(parsed);
        assertEquals("BOOK", parsed.type());
        assertEquals(7001L, parsed.customerId());

        when(valueOps.get("ktv:ai:confirm:missing")).thenReturn(null);
        assertNull(store.get("missing"));
        when(valueOps.get("ktv:ai:confirm:blank")).thenReturn("  ");
        assertNull(store.get("blank"));
        when(valueOps.get("ktv:ai:confirm:corrupt")).thenReturn("{bad");
        assertNull(store.get("corrupt"));
        assertNull(store.get(null));
        assertNull(store.get("  "));
    }

    @Test
    @DisplayName("consume：GETDEL 原子消费并解析；缺失/损坏/空返回 null")
    void consumeUsesGetAndDelete() {
        String json = JSON.writeValueAsString(PendingAction.cancel(
                7001L, 9001L, "BK9001", EXPIRES));
        when(valueOps.getAndDelete("ktv:ai:confirm:tok-1")).thenReturn(json);

        PendingAction parsed = store.consume("tok-1");
        assertNotNull(parsed);
        assertEquals("CANCEL", parsed.type());
        assertEquals(9001L, parsed.bookingId());
        verify(valueOps).getAndDelete("ktv:ai:confirm:tok-1");

        when(valueOps.getAndDelete("ktv:ai:confirm:gone")).thenReturn(null);
        assertNull(store.consume("gone"));
        when(valueOps.getAndDelete("ktv:ai:confirm:corrupt")).thenReturn("{bad");
        assertNull(store.consume("corrupt"));
        assertNull(store.consume(null));
        assertNull(store.consume("  "));
    }

    @Test
    @DisplayName("delete：按 key 删除 pending；空白 token 忽略；Redis 异常向上抛出")
    void deleteRemovesPendingKeyAndIgnoresBlank() {
        store.delete("tok-1");
        verify(redisTemplate).delete("ktv:ai:confirm:tok-1");

        store.delete(null);
        store.delete("  ");
        verify(redisTemplate, org.mockito.Mockito.times(1)).delete(anyString());

        when(redisTemplate.delete("ktv:ai:confirm:boom")).thenThrow(new RuntimeException("redis down"));
        assertThrows(RuntimeException.class, () -> store.delete("boom"));
    }

    @Test
    @DisplayName("Redis 异常不吞（get/save/consume 向上抛出）；save 空参数抛 IllegalArgumentException")
    void redisErrorsPropagateAndInvalidArgsRejected() {
        when(valueOps.get("ktv:ai:confirm:tok-1")).thenThrow(new RuntimeException("redis down"));
        assertThrows(RuntimeException.class, () -> store.get("tok-1"));

        when(valueOps.getAndDelete("ktv:ai:confirm:tok-1")).thenThrow(new RuntimeException("redis down"));
        assertThrows(RuntimeException.class, () -> store.consume("tok-1"));

        doThrow(new RuntimeException("redis down"))
                .when(valueOps).set(anyString(), anyString(), eq(AiPendingActionStore.TTL));
        assertThrows(RuntimeException.class, () -> store.save("tok-1",
                PendingAction.cancel(7001L, 9001L, "BK9001", EXPIRES)));

        assertThrows(IllegalArgumentException.class, () -> store.save(null,
                PendingAction.cancel(7001L, 9001L, "BK9001", EXPIRES)));
        assertThrows(IllegalArgumentException.class, () -> store.save("  ",
                PendingAction.cancel(7001L, 9001L, "BK9001", EXPIRES)));
        assertThrows(IllegalArgumentException.class, () -> store.save("tok-1", null));
    }
}
