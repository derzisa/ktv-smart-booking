package com.ktv.ai.storage;

import com.ktv.ai.model.record.storage.PendingAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

/**
 * AI 两阶段确认的待确认动作暂存（token → BOOK/CANCEL 动作快照，TTL 300s）：confirm 时取出校验归属并 GETDEL 一次性消费。
 *
 * <p>key = {@code ktv:ai:confirm:{token}}，TTL 300 秒。
 *
 * <p>BOOK：{@code {type:"BOOK", customerId, roomId, setMealId, startTime, quotedAmount, expiresAt}}；
 * CANCEL：{@code {type:"CANCEL", customerId, bookingId, bookingNo, expiresAt}}。
 *
 * <p>get 供 confirm 在消费前做归属校验（不得消费他人 token）；consume 用 Redis GETDEL 原子一次性消费，
 * 并发/重复确认只有一次能拿到值；Redis 异常不吞（由 AiConfirmServiceImpl 统一映射 50301）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiPendingActionStore {

    /** key 前缀：完整 key = ktv:ai:confirm:{token} */
    public static final String KEY_PREFIX = "ktv:ai:confirm:";
    /** pending 有效期：300 秒 */
    public static final Duration TTL = Duration.ofSeconds(300);
    public static final String TYPE_BOOK = PendingAction.TYPE_BOOK;
    public static final String TYPE_CANCEL = PendingAction.TYPE_CANCEL;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StringRedisTemplate stringRedisTemplate;

    public static String key(String token) {
        return KEY_PREFIX + token;
    }

    /** 写入 pending（TTL 300s）；Redis 异常向上抛出。 */
    public void save(String token, PendingAction action) {
        if (token == null || token.isBlank() || action == null) {
            throw new IllegalArgumentException("token/action 不能为空");
        }
        stringRedisTemplate.opsForValue().set(key(token), JSON.writeValueAsString(action), TTL);
    }

    /** 读取 pending（不消费）：不存在/空白/JSON 损坏返回 null；Redis 异常向上抛出。 */
    public PendingAction get(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String raw = stringRedisTemplate.opsForValue().get(key(token));
        return parse(raw);
    }

    /** 原子一次性消费（GETDEL）：返回 null 表示不存在/已过期/已被并发消费；Redis 异常向上抛出。 */
    public PendingAction consume(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String raw = stringRedisTemplate.opsForValue().getAndDelete(key(token));
        return parse(raw);
    }

    /**
     * 删除 pending（对话取消清理用）：token 空白直接忽略；Redis 异常向上抛出，
     * 由调用方（取消分支）按 best-effort 处理（只 warn 不抛）。不改变 save/get/consume 既有行为。
     */
    public void delete(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        stringRedisTemplate.delete(key(token));
    }

    private static PendingAction parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return JSON.readValue(raw, PendingAction.class);
        } catch (Exception ex) {
            // 不打印 token/内容；损坏按不存在处理（confirm 映射 40903）
            log.warn("AI确认pending JSON解析失败：{}", ex.getClass().getSimpleName());
            return null;
        }
    }
}
