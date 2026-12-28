package com.ktv.ai.storage;

import com.ktv.ai.model.record.storage.SessionData;
import com.ktv.ai.model.record.storage.SessionMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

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
 * AiSessionStore 单测：key/TTL/JSON 结构、只保留最近 10 条、缺失/损坏返回 null、Redis 异常不吞。
 */
@DisplayName("AiSessionStore 会话存储")
class AiSessionStoreTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private AiSessionStore store;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        store = new AiSessionStore(redisTemplate);
    }

    @Test
    @DisplayName("key 前缀固定为 ktv:ai:session:{sessionId}，TTL=30min，上限=10 条")
    void constants() {
        assertEquals("ktv:ai:session:", AiSessionStore.KEY_PREFIX);
        assertEquals("ktv:ai:session:s-1", AiSessionStore.key("s-1"));
        assertEquals(Duration.ofMinutes(30), AiSessionStore.TTL);
        assertEquals(10, AiSessionStore.MAX_MESSAGES);
    }

    @Test
    @DisplayName("save：写 JSON（customerId + messages）并刷新 30min TTL")
    void saveWritesJsonWithTtl() {
        store.save("s-1", 7001L, List.of(
                new SessionMessage("USER", "你好"),
                new SessionMessage("ASSISTANT", "您好")));

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("ktv:ai:session:s-1"), jsonCaptor.capture(), eq(Duration.ofMinutes(30)));
        String json = jsonCaptor.getValue();
        assertTrue(json.contains("\"customerId\":7001"));
        assertTrue(json.contains("\"messages\""));

        SessionData parsed = JSON.readValue(json, SessionData.class);
        assertEquals(7001L, parsed.customerId());
        assertEquals(2, parsed.messages().size());
        assertEquals("USER", parsed.messages().get(0).role());
        assertEquals("你好", parsed.messages().get(0).content());
        assertEquals("ASSISTANT", parsed.messages().get(1).role());
        assertEquals("您好", parsed.messages().get(1).content());
    }

    @Test
    @DisplayName("save：超过 10 条只保留最近 10 条（按时间顺序）")
    void saveTrimsToLastTenMessages() {
        List<SessionMessage> messages = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            messages.add(new SessionMessage(i % 2 == 1 ? "USER" : "ASSISTANT", "m" + i));
        }

        store.save("s-2", 7001L, messages);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOps).set(eq("ktv:ai:session:s-2"), jsonCaptor.capture(), eq(Duration.ofMinutes(30)));
        SessionData parsed = JSON.readValue(jsonCaptor.getValue(), SessionData.class);
        assertEquals(10, parsed.messages().size());
        assertEquals("m3", parsed.messages().get(0).content());
        assertEquals("m12", parsed.messages().get(9).content());
    }

    @Test
    @DisplayName("get：解析 JSON；不存在/空白/损坏均返回 null")
    void getParsesOrReturnsNull() {
        when(valueOps.get("ktv:ai:session:s-1")).thenReturn(
                "{\"customerId\":7001,\"messages\":[{\"role\":\"USER\",\"content\":\"你好\"}]}");

        SessionData session = store.get("s-1");
        assertNotNull(session);
        assertEquals(7001L, session.customerId());
        assertEquals(1, session.messages().size());
        assertEquals("你好", session.messages().get(0).content());

        when(valueOps.get("ktv:ai:session:missing")).thenReturn(null);
        assertNull(store.get("missing"));

        when(valueOps.get("ktv:ai:session:blank")).thenReturn("  ");
        assertNull(store.get("blank"));

        when(valueOps.get("ktv:ai:session:corrupt")).thenReturn("{bad json");
        assertNull(store.get("corrupt"));

        assertNull(store.get(null));
        assertNull(store.get("  "));
    }

    @Test
    @DisplayName("Redis 异常不吞（不 fail-open）：get/save 直接向上抛出")
    void redisErrorsPropagate() {
        when(valueOps.get("ktv:ai:session:s-1")).thenThrow(new RuntimeException("redis down"));
        assertThrows(RuntimeException.class, () -> store.get("s-1"));

        doThrow(new RuntimeException("redis down"))
                .when(valueOps).set(anyString(), anyString(), eq(AiSessionStore.TTL));
        assertThrows(RuntimeException.class, () -> store.save("s-1", 7001L, List.of()));
    }

    @Test
    @DisplayName("save：sessionId/customerId 为空抛 IllegalArgumentException")
    void saveRejectsBlankIds() {
        assertThrows(IllegalArgumentException.class, () -> store.save(null, 7001L, List.of()));
        assertThrows(IllegalArgumentException.class, () -> store.save("  ", 7001L, List.of()));
        assertThrows(IllegalArgumentException.class, () -> store.save("s-1", null, List.of()));
    }
}
