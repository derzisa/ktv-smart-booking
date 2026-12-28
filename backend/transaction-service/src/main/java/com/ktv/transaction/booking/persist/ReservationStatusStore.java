package com.ktv.transaction.booking.persist;

import com.ktv.transaction.booking.record.ReservationStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

/**
 * V4 异步创建状态存储（Redis）：key = {@code ktv:booking:reservation:{bookingId}}，TTL 10 分钟。
 *
 * <p>只存 PENDING / FAILED（成功以 DB booking 存在为准，消费端成功后 remove）；
 * 值为 JSON：{@code {"status":"PENDING|FAILED","customerId":"<Long字符串>","code":<int|null>,"message":"<文案|null>"}}。
 *
 * <p>Redis 异常一律 WARN 后 fail-open：mark 失败不阻断主流程（DB 仍会终审落库），
 * get 失败返回 null（查询按 PENDING 处理），remove 失败只 WARN。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationStatusStore {

    /** key 前缀：完整 key = ktv:booking:reservation:{bookingId} */
    public static final String KEY_PREFIX = "ktv:booking:reservation:";
    /** 状态 key TTL：10 分钟（覆盖前端轮询窗口） */
    public static final Duration TTL = Duration.ofMinutes(10);
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_FAILED = "FAILED";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StringRedisTemplate stringRedisTemplate;

    public static String key(Long bookingId) {
        return KEY_PREFIX + bookingId;
    }

    /** 写 PENDING（发消息前调用，保证 202 后立即轮询不会落到 unknown id）。 */
    public void markPending(Long bookingId, Long customerId) {
        write(bookingId, new ReservationStatus(STATUS_PENDING, customerId, null, null));
    }

    /** 写 FAILED（消费端确定性业务失败/系统异常超限时调用）。 */
    public void markFailed(Long bookingId, Long customerId, int code, String message) {
        write(bookingId, new ReservationStatus(STATUS_FAILED, customerId, code, message));
    }

    private void write(Long bookingId, ReservationStatus status) {
        if (bookingId == null) {
            return;
        }
        try {
            stringRedisTemplate.opsForValue().set(key(bookingId), JSON.writeValueAsString(status), TTL);
        } catch (Exception | LinkageError ex) {
            // Redis 故障不能阻断创建/消费主流程：WARN 后 fail-open
            log.warn("V4预约状态写入Redis失败(fail-open) bookingId={} status={}：{}",
                    bookingId, status.status(), ex.toString());
        }
    }

    /** 成功后清理状态 key（DB 存在优先 SUCCESS，Redis 不需要存 SUCCESS）；失败只 WARN。 */
    public void remove(Long bookingId) {
        if (bookingId == null) {
            return;
        }
        try {
            stringRedisTemplate.delete(key(bookingId));
        } catch (Exception | LinkageError ex) {
            log.warn("V4预约状态清理Redis失败(fail-open) bookingId={}：{}", bookingId, ex.toString());
        }
    }

    /** 读取状态；不存在/Redis 异常/解析失败均返回 null（调用方按 PENDING 处理）。 */
    public ReservationStatus get(Long bookingId) {
        if (bookingId == null) {
            return null;
        }
        try {
            String raw = stringRedisTemplate.opsForValue().get(key(bookingId));
            if (raw == null || raw.isBlank()) {
                return null;
            }
            return JSON.readValue(raw, ReservationStatus.class);
        } catch (Exception | LinkageError ex) {
            log.warn("V4预约状态读取Redis失败(fail-open) bookingId={}：{}", bookingId, ex.toString());
            return null;
        }
    }
}
