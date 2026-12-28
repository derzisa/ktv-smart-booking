package com.ktv.transaction.booking.lock;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * redisson 模式策略：抢 {@code ktv:booking:lock:{roomId}}，短等待 2s + 租约 10s。
 *
 * <p>Redis 只是"排队"，不批准预约：拿到锁仍要进 Guard 事务做最终裁决；
 * 等锁超时按 40901 冲突返回。Redis 客户端缺失、执行异常、{@code LinkageError} 时
 * fail-open 回 Guard，并熔断 30s；等待被中断时恢复中断标记并 fail-open，不熔断。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "booking.lock.mode", havingValue = "redisson")
public class RedissonLockStrategy implements LockStrategy {

    /** 锁 key：一间包厢一把锁 */
    public static final String LOCK_KEY_PREFIX = "ktv:booking:lock:";
    /** 等锁上限：抢不到就按冲突返回，不把请求拖长 */
    static final long WAIT_SECONDS = 2L;
    /** 租约：持有上限，防止线程挂掉后锁永不释放 */
    static final long LEASE_SECONDS = 10L;
    /** Redis 故障后的熔断窗口 */
    static final long DOWN_COOLDOWN_MILLIS = 30_000L;

    private final ObjectProvider<RedissonClient> clientProvider;

    /** Redis 故障熔断截止时间；期间直接 fail-open，不再尝试连接 */
    private volatile long redisDownUntil = 0L;

    public RedissonLockStrategy(ObjectProvider<RedissonClient> clientProvider) {
        this.clientProvider = clientProvider;
    }

    @Override
    public LockHandleResult acquire(Long roomId) {
        long startNanos = System.nanoTime();
        // 1、客户端缺失（启动时连不上）或处于熔断窗口：fail-open 回 Guard
        RedissonClient client = availableClient();
        if (client == null) {
            return LockHandleResult.passed(LockPath.FAIL_OPEN, elapsedMillis(startNanos));
        }
        // 2、抢锁：短等待 + 租约；超时按 40901 冲突返回，不抛底层异常给上层
        try {
            RLock lock = client.getLock(LOCK_KEY_PREFIX + roomId);
            boolean locked = lock.tryLock(WAIT_SECONDS, LEASE_SECONDS, TimeUnit.SECONDS);
            long waitMillis = elapsedMillis(startNanos);
            if (!locked) {
                log.info("房间 {} 抢 Redis 锁超时（等 {}s），按 40901 冲突处理", roomId, WAIT_SECONDS);
                return LockHandleResult.conflict(waitMillis);
            }
            return LockHandleResult.held(waitMillis, () -> release(roomId, lock));
        } catch (InterruptedException ex) {
            // 线程被中断：恢复中断标记，fail-open 回 Guard（不熔断，中断不是 Redis 故障）
            Thread.currentThread().interrupt();
            log.warn("房间 {} 抢锁等待被中断，fail-open 回 MySQL Guard", roomId);
            return LockHandleResult.passed(LockPath.FAIL_OPEN, elapsedMillis(startNanos));
        } catch (Exception | LinkageError ex) {
            degrade(roomId, ex);
            return LockHandleResult.passed(LockPath.FAIL_OPEN, elapsedMillis(startNanos));
        }
    }

    /** 当前是否真的在用 Redisson：客户端已连上。测试与排障用。 */
    public boolean isActive() {
        return clientProvider.getIfAvailable() != null;
    }

    /** 只有真正持有锁的线程才 unlock；租约过期或 Redis 异常只记日志。 */
    private void release(Long roomId, RLock lock) {
        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
        } else {
            log.warn("房间 {} 锁租约（{}s）已过期，不再 unlock", roomId, LEASE_SECONDS);
        }
    }

    private RedissonClient availableClient() {
        RedissonClient client = clientProvider.getIfAvailable();
        if (client == null || System.currentTimeMillis() < redisDownUntil) {
            return null;
        }
        return client;
    }

    private void degrade(Long roomId, Throwable ex) {
        redisDownUntil = System.currentTimeMillis() + DOWN_COOLDOWN_MILLIS;
        log.warn("Redis 抢房间 {} 锁失败，{} 秒内 fail-open 走 MySQL Guard：{}",
                roomId, DOWN_COOLDOWN_MILLIS / 1000, ex.toString());
    }

    private static long elapsedMillis(long startNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
    }
}
