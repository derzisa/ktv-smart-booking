package com.ktv.transaction.booking.lock;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.config.BookingStrategyConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 锁策略装配与策略实现：开关、抢锁超时、租约释放、fail-open 与熔断、线程中断。
 * 不连真实 Redis，Redisson 客户端用替身，验证的是"锁出问题时永远回 Guard"的边界。
 */
@DisplayName("锁策略装配与实现")
class LockStrategyTest {

    private static final long ROOM_ID = 7L;
    private static final String LOCK_KEY = RedissonLockStrategy.LOCK_KEY_PREFIX + ROOM_ID;

    private RedissonClient client;
    private RLock lock;
    private ObjectProvider<RedissonClient> clientProvider;
    private RedissonLockStrategy redissonStrategy;
    private ObjectProvider<RedissonLockStrategy> strategyProvider;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        client = mock(RedissonClient.class);
        lock = mock(RLock.class);
        clientProvider = mock(ObjectProvider.class);
        redissonStrategy = new RedissonLockStrategy(clientProvider);
        strategyProvider = mock(ObjectProvider.class);
        when(strategyProvider.getIfAvailable()).thenReturn(redissonStrategy);
    }

    private LockMode modeOf(String mode) {
        return new BookingStrategyConfig().bookingLockMode(mode);
    }

    private LockStrategy strategyOf(String mode) {
        return new BookingStrategyConfig().bookingLockStrategy(new GuardLockStrategy(), strategyProvider, modeOf(mode));
    }

    @Test
    @DisplayName("guard 模式：完全碰不到 Redisson，换手即放行；LockPath/LockMode 日志值显式映射")
    void guardModeNeverTouchesRedisson() {
        assertEquals("guard", LockPath.GUARD.logValue());
        assertEquals("redisson", LockPath.REDISSON.logValue());
        assertEquals("redisson-fail-open", LockPath.FAIL_OPEN.logValue());
        assertEquals("guard", LockMode.GUARD.logValue());
        assertEquals("redisson", LockMode.REDISSON.logValue());

        LockMode mode = modeOf("guard");
        LockStrategy strategy = strategyOf("guard");

        assertEquals(LockMode.GUARD, mode);
        assertEquals("guard", mode.logValue());
        assertTrue(strategy instanceof GuardLockStrategy);
        try (LockHandleResult handle = strategy.acquire(ROOM_ID)) {
            assertTrue(handle.isAcquired());
            assertEquals(LockPath.GUARD, handle.getPath());
            assertEquals("guard", handle.getPathLogValue());
            assertEquals(0L, handle.getWaitMillis());
        }

        verifyNoInteractions(strategyProvider, clientProvider, client);
        assertFalse(redissonStrategy.isActive());
    }

    @Test
    @DisplayName("非法开关值按 guard 处理，不把 Redis 拉进主链路")
    void unknownModeFallsBackToGuard() {
        LockMode mode = modeOf("redis");
        LockStrategy strategy = strategyOf("redis");

        assertEquals(LockMode.GUARD, mode);
        try (LockHandleResult handle = strategy.acquire(ROOM_ID)) {
            assertTrue(handle.isAcquired());
            assertEquals(LockPath.GUARD, handle.getPath());
        }
        verifyNoInteractions(strategyProvider, clientProvider, client);
    }

    @Test
    @DisplayName("redisson 模式拿到锁：路径为 redisson，close 时 unlock")
    void redissonModeLocksAndReleases() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS))
                .thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        LockStrategy strategy = strategyOf("redisson");

        assertTrue(redissonStrategy.isActive());
        try (LockHandleResult handle = strategy.acquire(ROOM_ID)) {
            assertTrue(handle.isAcquired());
            assertEquals(LockPath.REDISSON, handle.getPath());
            assertEquals("redisson", handle.getPathLogValue());
        }

        verify(lock).unlock();
    }

    @Test
    @DisplayName("等锁超时：isAcquired=false（调用方转 40901），close 不误 unlock")
    void lockWaitTimeoutReturnsConflict() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS))
                .thenReturn(false);
        LockStrategy strategy = strategyOf("redisson");

        LockHandleResult handle = strategy.acquire(ROOM_ID);

        assertFalse(handle.isAcquired());
        assertEquals(LockPath.REDISSON, handle.getPath());
        assertEquals("redisson", handle.getPathLogValue());
        handle.close();
        verify(lock, never()).unlock();
    }

    @Test
    @DisplayName("Redis 执行异常：fail-open 回 Guard，并熔断 30s 内不再尝试")
    void redisExceptionFailsOpenAndTripsCircuit() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS))
                .thenThrow(new IllegalStateException("redis down"));
        LockStrategy strategy = strategyOf("redisson");

        LockHandleResult first = strategy.acquire(ROOM_ID);
        assertTrue(first.isAcquired(), "Redis 故障必须 fail-open，不能把预约全拒掉");
        assertEquals(LockPath.FAIL_OPEN, first.getPath());
        assertEquals("redisson-fail-open", first.getPathLogValue());

        LockHandleResult second = strategy.acquire(ROOM_ID);
        assertTrue(second.isAcquired());
        assertEquals(LockPath.FAIL_OPEN, second.getPath());

        verify(client, times(1)).getLock(LOCK_KEY);
        first.close();
        second.close();
    }

    @Test
    @DisplayName("LinkageError（如 Netty 不兼容）：同样 fail-open 回 Guard")
    void linkageErrorFailsOpen() {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenThrow(new NoClassDefFoundError("io/netty/channel/EventLoopGroup"));
        LockStrategy strategy = strategyOf("redisson");

        try (LockHandleResult handle = strategy.acquire(ROOM_ID)) {
            assertTrue(handle.isAcquired());
            assertEquals(LockPath.FAIL_OPEN, handle.getPath());
        }
    }

    @Test
    @DisplayName("等锁被中断：恢复中断标记并 fail-open，不熔断")
    void interruptedWaitFailsOpenAndRestoresFlag() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS))
                .thenThrow(new InterruptedException("cancel"));
        LockStrategy strategy = strategyOf("redisson");

        try {
            LockHandleResult handle = strategy.acquire(ROOM_ID);
            assertTrue(handle.isAcquired());
            assertEquals(LockPath.FAIL_OPEN, handle.getPath());
            assertTrue(Thread.currentThread().isInterrupted(), "中断标记必须恢复");
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    @DisplayName("redisson 模式但客户端/策略 bean 缺失：一律 fail-open 回 Guard，不抛异常")
    void missingClientOrStrategyFailsOpen() {
        // 场景一：策略在，但启动时连不上 Redis（RedissonClient 为 null）
        when(clientProvider.getIfAvailable()).thenReturn(null);
        LockStrategy strategy = strategyOf("redisson");

        assertFalse(redissonStrategy.isActive());
        try (LockHandleResult handle = strategy.acquire(ROOM_ID)) {
            assertTrue(handle.isAcquired());
            assertEquals(LockPath.FAIL_OPEN, handle.getPath());
        }

        // 场景二：条件策略 bean 本身缺失，选择器仍然不能抛异常
        when(strategyProvider.getIfAvailable()).thenReturn(null);
        try (LockHandleResult handle = strategy.acquire(ROOM_ID)) {
            assertTrue(handle.isAcquired());
            assertEquals(LockPath.FAIL_OPEN, handle.getPath());
        }
    }

    @Test
    @DisplayName("租约已过期：close 不调用 unlock，只记日志")
    void expiredLeaseDoesNotUnlock() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS))
                .thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(false);
        LockStrategy strategy = strategyOf("redisson");

        LockHandleResult handle = strategy.acquire(ROOM_ID);
        handle.close();

        verify(lock, never()).unlock();
    }

    @Test
    @DisplayName("execute guard：直接执行 action，不创建 handle、不碰 Redis")
    void executeGuardRunsActionDirectly() {
        LockStrategy strategy = strategyOf("guard");

        String result = strategy.execute(ROOM_ID, () -> "ok");

        assertEquals("ok", result);
        verifyNoInteractions(strategyProvider, clientProvider, client);
    }

    @Test
    @DisplayName("execute guard：action 抛异常原样透出，不碰 Redis")
    void executeGuardPropagatesActionException() {
        LockStrategy strategy = strategyOf("guard");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> strategy.execute(ROOM_ID, () -> {
                    throw new IllegalStateException("action boom");
                }));

        assertEquals("action boom", ex.getMessage());
        verifyNoInteractions(strategyProvider, clientProvider, client);
    }

    @Test
    @DisplayName("execute redisson：拿到锁后执行 action 并自动释放")
    void executeRedissonRunsActionAndReleasesLock() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        LockStrategy strategy = strategyOf("redisson");

        String result = strategy.execute(ROOM_ID, () -> "ok");

        assertEquals("ok", result);
        verify(lock).unlock();
    }

    @Test
    @DisplayName("execute redisson：等锁超时抛 40901，不执行 action")
    void executeRedissonTimeoutThrowsConflictWithoutAction() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS)).thenReturn(false);
        LockStrategy strategy = strategyOf("redisson");
        java.util.concurrent.atomic.AtomicBoolean executed = new java.util.concurrent.atomic.AtomicBoolean(false);

        BizException ex = assertThrows(BizException.class,
                () -> strategy.execute(ROOM_ID, () -> {
                    executed.set(true);
                    return "ok";
                }));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode());
        assertFalse(executed.get(), "等锁超时不得执行 action");
        verify(lock, never()).unlock();
    }

    @Test
    @DisplayName("execute redisson：action 抛异常仍释放锁，异常原样透出")
    void executeRedissonReleasesLockWhenActionThrows() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        LockStrategy strategy = strategyOf("redisson");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> strategy.execute(ROOM_ID, () -> {
                    throw new IllegalStateException("action boom");
                }));

        assertEquals("action boom", ex.getMessage());
        verify(lock).unlock();
    }

    @Test
    @DisplayName("释放锁抛异常：吞掉，不影响事务结果")
    void unlockFailureIsSwallowed() throws Exception {
        when(clientProvider.getIfAvailable()).thenReturn(client);
        when(client.getLock(LOCK_KEY)).thenReturn(lock);
        when(lock.tryLock(2L, 10L, TimeUnit.SECONDS))
                .thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        doThrow(new IllegalStateException("unlock boom")).when(lock).unlock();
        LockStrategy strategy = strategyOf("redisson");

        LockHandleResult handle = strategy.acquire(ROOM_ID);

        assertDoesNotThrow(handle::close);
    }
}
