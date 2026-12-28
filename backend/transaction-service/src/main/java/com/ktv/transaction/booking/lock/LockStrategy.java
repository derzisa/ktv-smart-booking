package com.ktv.transaction.booking.lock;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;

import java.util.function.Supplier;

/**
 * 按房锁策略：guard 模式空操作放行，redisson 模式抢 Redis 锁。
 * 新增锁实现时只加策略，不改调用方。
 */
public interface LockStrategy {

    /**
     * 抢这间包厢的锁；返回结果必须交给 try-with-resources 使用。
     *
     * @param roomId 包厢 ID
     */
    LockHandleResult acquire(Long roomId);

    /**
     * 按房锁执行：获取锁后执行 action，等锁超时按 40901 冲突，执行完自动释放。
     */
    default <T> T execute(Long roomId, Supplier<T> action) {
        try (LockHandleResult handle = acquire(roomId)) {
            if (!handle.isAcquired()) {
                throw new BizException(ResultCode.BOOKING_TIME_CONFLICT);
            }
            return action.get();
        }
    }
}
