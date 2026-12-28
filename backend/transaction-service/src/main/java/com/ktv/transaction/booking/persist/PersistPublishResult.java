package com.ktv.transaction.booking.persist;

/**
 * V4 落库消息短等 confirm 的结果（500ms）：
 * <ul>
 *   <li>{@link #ACKED}：broker 确认收到，返回 202 走轮询；</li>
 *   <li>{@link #FAILED}：发送异常或 broker nack（确定失败），先释放 hold 再回落 sync；</li>
 *   <li>{@link #UNKNOWN}：confirm 超时/结果不明，不回退不释放 hold，按 202 走轮询（避免双写）。</li>
 * </ul>
 */
public enum PersistPublishResult {
    ACKED,
    FAILED,
    UNKNOWN
}
