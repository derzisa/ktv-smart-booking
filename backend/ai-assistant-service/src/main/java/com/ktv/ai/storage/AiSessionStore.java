package com.ktv.ai.storage;

import com.ktv.ai.model.record.storage.SessionData;
import com.ktv.ai.model.record.storage.SessionMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 对话会话存储（不建表）：key = {@code ktv:ai:session:{sessionId}}，TTL 30 分钟。
 *
 * <p>value 为 JSON：{@code {"customerId":123,"messages":[{"role":"USER|ASSISTANT","content":"..."}]}}；
 * 只保留最近 {@value #MAX_MESSAGES} 条消息（5 轮，按时间顺序）；每次成功对话写入时刷新 TTL。
 *
 * <p>Redis 异常不吞（不 fail-open）：直接向上抛出，由 AiChatServiceImpl 统一映射 50301。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiSessionStore {

    /** key 前缀：完整 key = ktv:ai:session:{sessionId} */
    public static final String KEY_PREFIX = "ktv:ai:session:";
    /** 会话 TTL：30 分钟（每次成功对话刷新） */
    public static final Duration TTL = Duration.ofMinutes(30);
    /** 只保留最近 10 条消息（5 轮） */
    public static final int MAX_MESSAGES = 10;
    public static final String ROLE_USER = "USER";
    public static final String ROLE_ASSISTANT = "ASSISTANT";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StringRedisTemplate stringRedisTemplate;

    public static String key(String sessionId) {
        return KEY_PREFIX + sessionId;
    }

    /**
     * 读取会话：不存在/空白/JSON 损坏返回 null（调用方按新建会话处理）；Redis 异常向上抛出。
     */
    public SessionData get(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        String raw = stringRedisTemplate.opsForValue().get(key(sessionId));
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return JSON.readValue(raw, SessionData.class);
        } catch (Exception ex) {
            log.warn("AI会话JSON解析失败，按不存在处理 sessionId={}：{}", sessionId, ex.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * 写入会话并刷新 TTL（30 分钟）；只保留最近 10 条消息；Redis 异常向上抛出。
     */
    public void save(String sessionId, Long customerId, List<SessionMessage> messages) {
        if (sessionId == null || sessionId.isBlank() || customerId == null) {
            throw new IllegalArgumentException("sessionId/customerId 不能为空");
        }
        List<SessionMessage> normalized = messages == null ? new ArrayList<>() : new ArrayList<>(messages);
        if (normalized.size() > MAX_MESSAGES) {
            normalized = new ArrayList<>(normalized.subList(normalized.size() - MAX_MESSAGES, normalized.size()));
        }
        String json = JSON.writeValueAsString(new SessionData(customerId, normalized));
        stringRedisTemplate.opsForValue().set(key(sessionId), json, TTL);
    }
}
