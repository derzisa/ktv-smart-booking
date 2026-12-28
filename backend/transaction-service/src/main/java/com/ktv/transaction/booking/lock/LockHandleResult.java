package com.ktv.transaction.booking.lock;

import lombok.extern.slf4j.Slf4j;

/**
 * 一次抢锁的结果：是否拿到、等了多久、走的哪条路径，并负责释放。
 *
 * <p>调用方必须在 {@code try-with-resources} 里使用；{@link #close()} 只执行策略给的释放动作，
 * 释放失败只记日志，不影响事务结果。
 */
@Slf4j
public class LockHandleResult implements AutoCloseable {

    private final boolean acquired;
    private final long waitMillis;
    private final LockPath path;
    /** 释放动作；空操作/fail-open 为 null */
    private final AutoCloseable releaser;

    private LockHandleResult(boolean acquired, long waitMillis, LockPath path, AutoCloseable releaser) {
        this.acquired = acquired;
        this.waitMillis = waitMillis;
        this.path = path;
        this.releaser = releaser;
    }

    /** 不需要释放的放行：guard 空操作或 fail-open 回 Guard。 */
    public static LockHandleResult passed(LockPath path, long waitMillis) {
        return new LockHandleResult(true, waitMillis, path, null);
    }

    /** 等锁超时：调用方按 40901 冲突处理。 */
    public static LockHandleResult conflict(long waitMillis) {
        return new LockHandleResult(false, waitMillis, LockPath.REDISSON, null);
    }

    /** 真正持有了锁，close 时执行释放动作。 */
    public static LockHandleResult held(long waitMillis, AutoCloseable releaser) {
        return new LockHandleResult(true, waitMillis, LockPath.REDISSON, releaser);
    }

    /** 是否拿到了锁；false 表示等锁超时。 */
    public boolean isAcquired() {
        return acquired;
    }

    /** 抢锁实际等了多久（毫秒），失败/降级也记录。 */
    public long getWaitMillis() {
        return waitMillis;
    }

    /** 本次走的路径（枚举）。 */
    public LockPath getPath() {
        return path;
    }

    /** 写日志用的稳定值：guard / redisson / redisson-fail-open。 */
    public String getPathLogValue() {
        return path.logValue();
    }

    @Override
    public void close() {
        if (releaser == null) {
            return;
        }
        try {
            releaser.close();
        } catch (Exception | LinkageError ex) {
            log.warn("释放房间锁失败，忽略：{}", ex.toString());
        }
    }
}
