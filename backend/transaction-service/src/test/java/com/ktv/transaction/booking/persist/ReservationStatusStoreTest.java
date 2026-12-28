package com.ktv.transaction.booking.persist;

import com.ktv.transaction.booking.record.ReservationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ReservationStatusStore 单测（mock StringRedisTemplate）：
 * key 前缀/JSON 字段/TTL 10min/markPending/markFailed/get/remove/Redis 异常 fail-open。
 */
@DisplayName("ReservationStatusStore")
class ReservationStatusStoreTest {

    private StringRedisTemplate stringRedisTemplate;
    private ValueOperations<String, String> valueOperations;
    private ReservationStatusStore store;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        stringRedisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        store = new ReservationStatusStore(stringRedisTemplate);
    }

    @Test
    @DisplayName("markPending：key=ktv:booking:reservation:{id}，JSON PENDING/customerId字符串，TTL 10min")
    void markPendingWritesKeyJsonAndTtl() {
        store.markPending(1001L, 7001L);

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq("ktv:booking:reservation:1001"), json.capture(), eq(Duration.ofMinutes(10)));
        String value = json.getValue();
        assertTrue(value.contains("\"status\":\"PENDING\""), value);
        assertTrue(value.contains("\"customerId\":\"7001\""), value);
        assertTrue(value.contains("\"code\":null"), value);
        assertTrue(value.contains("\"message\":null"), value);
    }

    @Test
    @DisplayName("markFailed：写 FAILED + code/message，TTL 10min")
    void markFailedWritesFailedStatus() {
        store.markFailed(1001L, 7001L, 40901, "预约时间区间冲突");

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq("ktv:booking:reservation:1001"), json.capture(), eq(Duration.ofMinutes(10)));
        String value = json.getValue();
        assertTrue(value.contains("\"status\":\"FAILED\""), value);
        assertTrue(value.contains("\"customerId\":\"7001\""), value);
        assertTrue(value.contains("\"code\":40901"), value);
        assertTrue(value.contains("\"message\":\"预约时间区间冲突\""), value);
    }

    @Test
    @DisplayName("get：解析 JSON 返回 ReservationStatus；缺失返回 null")
    void getParsesStatusAndHandlesMissing() {
        when(valueOperations.get("ktv:booking:reservation:1001"))
                .thenReturn("{\"status\":\"FAILED\",\"customerId\":\"7001\",\"code\":40901,\"message\":\"冲突\"}");

        ReservationStatus status = store.get(1001L);

        assertEquals("FAILED", status.status());
        assertEquals(7001L, status.customerId());
        assertEquals(40901, status.code());
        assertEquals("冲突", status.message());

        when(valueOperations.get("ktv:booking:reservation:1002")).thenReturn(null);
        assertNull(store.get(1002L));
    }

    @Test
    @DisplayName("remove：删除对应 key")
    void removeDeletesKey() {
        store.remove(1001L);
        verify(stringRedisTemplate).delete("ktv:booking:reservation:1001");
    }

    @Test
    @DisplayName("Redis 异常 fail-open：mark/get/remove 不抛异常，get 返回 null")
    void redisFailureFailsOpen() {
        doThrow(new IllegalStateException("redis down")).when(valueOperations)
                .set(anyString(), anyString(), eq(Duration.ofMinutes(10)));
        doThrow(new IllegalStateException("redis down")).when(valueOperations).get(anyString());
        doThrow(new IllegalStateException("redis down")).when(stringRedisTemplate).delete(anyString());

        assertDoesNotThrow(() -> store.markPending(1001L, 7001L));
        assertDoesNotThrow(() -> store.markFailed(1001L, 7001L, 50001, "系统繁忙"));
        assertDoesNotThrow(() -> store.remove(1001L));
        assertNull(store.get(1001L));
    }

    @Test
    @DisplayName("get：JSON 解析失败 fail-open 返回 null")
    void getInvalidJsonReturnsNull() {
        when(valueOperations.get("ktv:booking:reservation:1001")).thenReturn("not-json");

        assertNull(store.get(1001L));
    }
}
