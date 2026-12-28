package com.ktv.transaction.booking.lock;

import org.springframework.stereotype.Component;

/**
 * guard 模式策略：不碰 Redis，直接放行，保持 phase 1 原有行为。
 */
@Component
public class GuardLockStrategy implements LockStrategy {

    @Override
    public LockHandleResult acquire(Long roomId) {
        return LockHandleResult.passed(LockPath.GUARD, 0L);
    }
}
