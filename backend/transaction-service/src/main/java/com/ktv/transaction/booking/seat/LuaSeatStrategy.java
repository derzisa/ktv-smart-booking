package com.ktv.transaction.booking.seat;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.order.entity.OrderDO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * lua 模式座位策略：executeCreate 内先 Lua 原子检查+占位，成功才执行 next；DB 成功后转正，失败则撤销 hold。
 *
 * <p>Redis 不可用、脚本异常、组件缺失时 WARN 并回退 DB 路径（{@code seatPath=db-fallback}），不阻断下单。
 *
 * <p>V4 异步生命周期：{@link #holdForAsync(BookingDO)} 只做 Lua 占位（async hold TTL，默认 60s）；
 * {@link #confirmAfterPersist(BookingDO)} 在落库成功后转正；{@link #releaseAfterFailure(BookingDO)} 在确定失败时撤销。
 * async holdId 固定为 {@code String.valueOf(booking.getId())}（bookingId 即 reservationId），消费端凭 bookingId 即可 confirm/release；
 * 同步 {@link #executeCreate(BookingDO, Supplier)} 仍用随机 holdId + 30s TTL。
 */
@Slf4j
public class LuaSeatStrategy implements SeatStrategy {

    private final ObjectProvider<SeatOps> opsProvider;
    private final RedisSeatDao syncService;
    private final long holdTtlMs;
    /** V4 async hold 存活毫秒数（默认 60s，比同步 30s 长，覆盖 MQ 排队+消费+重试） */
    private final long asyncHoldTtlMs;

    public LuaSeatStrategy(ObjectProvider<SeatOps> opsProvider,
                           RedisSeatDao syncService,
                           @Value("${booking.seat.hold-ttl-seconds:30}") long holdTtlSeconds,
                           @Value("${booking.persist.async-hold-ttl-seconds:60}") long asyncHoldTtlSeconds) {
        this.opsProvider = opsProvider;
        this.syncService = syncService;
        this.holdTtlMs = TimeUnit.SECONDS.toMillis(holdTtlSeconds);
        this.asyncHoldTtlMs = TimeUnit.SECONDS.toMillis(asyncHoldTtlSeconds);
    }

    @Override
    public SeatJudgeMode getMode() {
        return SeatJudgeMode.LUA;
    }

    /**
     * 创建预约的唯一座位入口：把 Lua 生命周期（占位 → next 执行 → 转正/撤销）全部收在本方法内。
     *
     * @param booking 待创建的预约
     * @param next    实际写库动作（按房锁 + DB 终审），由调用方以 lambda 传入
     */
    @Override
    public OrderDO executeCreate(BookingDO booking, Supplier<OrderDO> next) {
        Long roomId = booking.getRoomId();
        long startMs = SeatTimeUtil.toMillis(booking.getStartTime());
        long endMs = SeatTimeUtil.toMillis(booking.getEndTime());
        long nowMs = System.currentTimeMillis();

        // SeatOps 缺失：降级 DB 路径，不碰 confirm/release/addSeat
        SeatOps ops = opsProvider.getIfAvailable();
        if (ops == null) {
            log.warn("seatMode={} seatPath=db-fallback roomId={} reason=SeatOps 缺失",
                    SeatJudgeMode.LUA.logValue(), roomId);
            return next.get();
        }

        // 只有 Redis/组件异常才降级；!held 的 40901 必须在 try/catch 之外，否则冲突会被误当故障降级
        String holdId = String.valueOf(IdWorker.getId());
        boolean held;
        try {
            held = ops.checkAndHold(roomId, startMs, endMs, nowMs, holdId, holdTtlMs);
        } catch (Exception | LinkageError ex) {
            log.warn("seatMode={} seatPath=db-fallback roomId={} reason=Lua 占位失败：{}",
                    SeatJudgeMode.LUA.logValue(), roomId, ex.toString());
            return next.get();
        }
        if (!held) {
            log.info("seatMode=lua seatPath=lua roomId={} luaConflict=true blocked=true", roomId);
            throw new BizException(ResultCode.BOOKING_TIME_CONFLICT);
        }

        // next（锁 + DB 终审）失败：撤销 hold 并原样抛错
        OrderDO order;
        try {
            order = next.get();
        } catch (RuntimeException ex) {
            releaseHoldQuietly(ops, roomId, startMs, holdId);
            throw ex;
        }
        // DB 已提交：转正失败只 WARN + addSeat 兜底，绝不 releaseHold
        confirmSafely(ops, booking, startMs, endMs, holdId);
        log.info("seatMode=lua seatPath=lua roomId={} bookingId={} success=true", roomId, booking.getId());
        return order;
    }

    /**
     * 异步创建第一步（API 端）：只做 Lua checkAndHold，不执行 DB。
     *
     * <p>async holdId 固定为 {@code String.valueOf(booking.getId())}，消费端凭 bookingId 即可 confirm/release。
     *
     * @return 占位成功返回 holdId（bookingId 字符串）；SeatOps 缺失/Redis 异常返回 null，由调用方回落 sync
     * @throws IllegalArgumentException booking 或 id 为空（任何 Redis 操作之前校验）
     * @throws BizException             40901 冲突（在 try/catch 之外抛出，不得被降级吞掉）
     */
    @Override
    public String holdForAsync(BookingDO booking) {
        // 必须预生成 bookingId（同时作为 reservationId 与 holdId），在任何 Redis 操作之前校验
        if (booking == null || booking.getId() == null) {
            throw new IllegalArgumentException("异步 hold 必须预生成 bookingId");
        }
        Long roomId = booking.getRoomId();
        SeatOps ops = opsProvider.getIfAvailable();
        if (ops == null) {
            log.warn("seatMode={} seatPath=db-fallback roomId={} reason=SeatOps 缺失",
                    SeatJudgeMode.LUA.logValue(), roomId);
            return null;
        }
        long startMs = SeatTimeUtil.toMillis(booking.getStartTime());
        long endMs = SeatTimeUtil.toMillis(booking.getEndTime());
        long nowMs = System.currentTimeMillis();
        String holdId = String.valueOf(booking.getId());

        // Redis/Lua 异常返回 null 回落 sync；!held 的 40901 必须在 try/catch 之外
        boolean held;
        try {
            held = ops.checkAndHold(roomId, startMs, endMs, nowMs, holdId, asyncHoldTtlMs);
        } catch (Exception | LinkageError ex) {
            log.warn("seatMode={} seatPath=db-fallback roomId={} reason=Lua 占位失败：{}",
                    SeatJudgeMode.LUA.logValue(), roomId, ex.toString());
            return null;
        }
        if (!held) {
            log.info("seatMode=lua seatPath=lua roomId={} luaConflict=true blocked=true", roomId);
            throw new BizException(ResultCode.BOOKING_TIME_CONFLICT);
        }
        log.info("seatMode=lua seatPath=lua roomId={} holdId={} asyncHold=true", roomId, holdId);
        return holdId;
    }

    /**
     * 异步创建第二步（消费端 DB 落库成功后）：把 async hold 转正。
     *
     * <p>复用 {@link #confirmSafely}：confirmHold 失败 WARN + addSeat 兜底，绝不 release（DB 已成功）；
     * hold 已过期时 Lua 仍会写正式占位，天然幂等。
     */
    @Override
    public void confirmAfterPersist(BookingDO booking) {
        if (booking == null || booking.getId() == null) {
            return;
        }
        SeatOps ops = opsProvider.getIfAvailable();
        if (ops == null) {
            long expiresAtMs = booking.getExpiresAt() == null ? 0L : SeatTimeUtil.toMillis(booking.getExpiresAt());
            log.warn("seatMode={} seatPath=db-fallback roomId={} reason=SeatOps 缺失，DB 已成功直接写正式占位",
                    SeatJudgeMode.LUA.logValue(), booking.getRoomId());
            writeSeatSafely(booking, expiresAtMs);
            return;
        }
        long startMs = SeatTimeUtil.toMillis(booking.getStartTime());
        long endMs = SeatTimeUtil.toMillis(booking.getEndTime());
        confirmSafely(ops, booking, startMs, endMs, String.valueOf(booking.getId()));
    }

    /**
     * 异步创建失败收尾（API/消费端确定失败时）：只释放 hold，不碰正式占位；失败只 WARN，靠 hold TTL 过期清理。
     */
    @Override
    public void releaseAfterFailure(BookingDO booking) {
        if (booking == null || booking.getId() == null) {
            return;
        }
        SeatOps ops = opsProvider.getIfAvailable();
        if (ops == null) {
            return;
        }
        long startMs = SeatTimeUtil.toMillis(booking.getStartTime());
        releaseHoldQuietly(ops, booking.getRoomId(), startMs, String.valueOf(booking.getId()));
    }

    /** 取消预约成功后的收尾：移除正式占位。 */
    @Override
    public void onBookingCancelled(Long roomId, Long bookingId) {
        removeSeatSafely(roomId, bookingId, "取消");
    }

    /** 超时关单成功后的收尾：移除正式占位。 */
    @Override
    public void onBookingExpired(Long roomId, Long bookingId) {
        removeSeatSafely(roomId, bookingId, "超时关单");
    }

    /** 支付成功后的收尾：PENDING_PAYMENT → CONFIRMED，把占位 expiresAt 清零。 */
    @Override
    public void onBookingPaid(Long roomId, Long bookingId) {
        try {
            syncService.updateSeatExpiresAt(roomId, bookingId, 0L);
        } catch (Exception | LinkageError ex) {
            log.warn("seatMode={} 刷新正式占位失败 roomId={} bookingId={}：{}",
                    SeatJudgeMode.LUA.logValue(), roomId, bookingId, ex.toString());
        }
    }

    /**
     * DB 已提交后的转正：confirmHold 失败只 WARN 并尝试 addSeat 兜底；
     * 全程吞 Exception/LinkageError（Error 不吞），绝不 releaseHold，保证订单正常返回。
     */
    private void confirmSafely(SeatOps ops, BookingDO booking, long startMs, long endMs, String holdId) {
        long expiresAtMs = booking.getExpiresAt() == null ? 0L : SeatTimeUtil.toMillis(booking.getExpiresAt());
        try {
            ops.confirmHold(booking.getRoomId(), startMs, endMs, holdId, booking.getId(), expiresAtMs);
            return;
        } catch (Exception | LinkageError ex) {
            log.warn("seatMode=lua seatPath=lua roomId={} 转正 hold 失败，兜底直接写正式占位：{}",
                    booking.getRoomId(), ex.toString());
        }
        writeSeatSafely(booking, expiresAtMs);
    }

    /** DB 未成功时撤销 hold：失败只 WARN（hold 靠 TTL 过期清理），不掩盖原始业务异常。 */
    private void releaseHoldQuietly(SeatOps ops, Long roomId, long startMs, String holdId) {
        try {
            ops.releaseHold(roomId, startMs, holdId);
        } catch (Exception | LinkageError ex) {
            log.warn("seatMode=lua seatPath=lua roomId={} 释放 hold 失败（将由 TTL 过期清理）：{}",
                    roomId, ex.toString());
        }
    }

    /** 转正兜底：直接写正式占位（confirmHold 失败时走这里），失败只 WARN。 */
    private void writeSeatSafely(BookingDO booking, long expiresAtMs) {
        try {
            syncService.addSeat(booking.getRoomId(), SeatTimeUtil.toMillis(booking.getStartTime()),
                    SeatTimeUtil.toMillis(booking.getEndTime()), booking.getId(), expiresAtMs);
        } catch (Exception | LinkageError ex) {
            log.warn("seatMode={} 写正式占位失败 roomId={} bookingId={}：{}",
                    SeatJudgeMode.LUA.logValue(), booking.getRoomId(), booking.getId(), ex.toString());
        }
    }

    /** 移除正式占位（取消/超时关单后），失败只 WARN。 */
    private void removeSeatSafely(Long roomId, Long bookingId, String action) {
        try {
            syncService.removeSeat(roomId, bookingId);
        } catch (Exception | LinkageError ex) {
            log.warn("seatMode={} {}后移除座位表占位失败 roomId={} bookingId={}：{}",
                    SeatJudgeMode.LUA.logValue(), action, roomId, bookingId, ex.toString());
        }
    }
}
