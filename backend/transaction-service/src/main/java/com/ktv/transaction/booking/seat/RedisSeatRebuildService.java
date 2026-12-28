package com.ktv.transaction.booking.seat;

import com.ktv.common.constant.BookingConstant;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.record.RebuildResult;
import com.ktv.transaction.booking.record.SeatMember;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DB → Redis 座位表重建器：把数据库里的有效占用整表重建成 Redis 座位表，并做差异校验。
 *
 * <p>使用场景：首次开启 V3、Redis 丢数据/重启后补数、发现座位表分歧后人工校准。
 * 幂等：每次先 SCAN 删除本前缀旧 key 再按 DB 重写，重复执行结果一致。
 */
@Slf4j
@Service
public class RedisSeatRebuildService {

    private final BookingMapper bookingMapper;
    private final RedisSeatDao syncService;
    private final SeatJudgeMode seatMode;
    private final boolean rebuildOnStartup;

    public RedisSeatRebuildService(BookingMapper bookingMapper,
                                   RedisSeatDao syncService,
                                   @Value("${booking.seat.mode:db}") String rawJudgeMode,
                                   @Value("${booking.seat.rebuild-on-startup:false}") boolean rebuildOnStartup) {
        this.bookingMapper = bookingMapper;
        this.syncService = syncService;
        this.seatMode = SeatJudgeMode.parse(rawJudgeMode);
        this.rebuildOnStartup = rebuildOnStartup;
    }

    /**
     * 执行重建：清旧 key → 读 DB 有效占用 → 写 Redis → 逐 key 差异校验。
     */
    public RebuildResult rebuild() {
        long nowMs = System.currentTimeMillis();

        // 第 1 步：SCAN 并删除本前缀旧座位表 key。
        //         只匹配 ktv:booking:booked:*，不会误删 ktv:booking:lock:* / ktv:booking:hold:*。
        List<String> oldKeys = syncService.scanSeatKeys();
        syncService.deleteKeys(oldKeys);

        // 第 2 步：从 DB 查全部有效占用（口径与 queryConflictCount 一致：生效状态 + PENDING 未过期）
        List<BookingDO> rows = bookingMapper.selectEffectiveSeats();

        // 第 3 步：按 DB 行写 Redis，同时记下"期望集合"，供第 4 步比对
        Map<String, Set<String>> expectedByKey = new HashMap<>();
        int written = 0;
        for (BookingDO row : rows) {
            if (row.getRoomId() == null || row.getStartTime() == null || row.getEndTime() == null) {
                continue;
            }
            long startMs = SeatTimeUtil.toMillis(row.getStartTime());
            long endMs = SeatTimeUtil.toMillis(row.getEndTime());
            long expiresAtMs = effectiveExpiresAtMs(row);
            // 防御：DB 查询已过滤过期 pending，这里再兜一层，避免边界时刻写入已过期占位
            if (expiresAtMs > 0 && expiresAtMs <= nowMs) {
                continue;
            }
            String bookedKey = RedisSeatKeys.bookedKey(row.getRoomId());
            String member = SeatMember.bookedMember(endMs, row.getId(), expiresAtMs);
            expectedByKey.computeIfAbsent(bookedKey, key -> new HashSet<>()).add(member);
            syncService.addSeat(row.getRoomId(), startMs, endMs, row.getId(), expiresAtMs);
            written++;
        }

        // 第 4 步：差异校验——把 Redis 读回来和期望集合逐 key 做对称差。
        //         不仅查期望里的 key，也把 Redis 里多出来的 key 纳入比对，防止残留脏数据被漏掉。
        Set<String> allKeys = new HashSet<>(expectedByKey.keySet());
        allKeys.addAll(syncService.scanSeatKeys());
        int divergence = 0;
        for (String bookedKey : allKeys) {
            Set<String> actual = syncService.readSeatMembers(bookedKey);
            Set<String> expected = expectedByKey.getOrDefault(bookedKey, Set.of());
            divergence += symmetricDifferenceSize(actual, expected);
        }

        log.info("座位表重建完成 seatMode={} dbRows={} written={} rooms={} divergence={}",
                seatMode.logValue(), rows.size(), written, expectedByKey.size(), divergence);
        return new RebuildResult(rows.size(), written, expectedByKey.size(), divergence);
    }

    /**
     * 启动时按配置自动重建：默认关闭；db 模式不碰 Redis，即使配置为 true 也跳过。
     * 重建失败只记 WARN，不阻断服务启动（Redis 不可用时业务仍可走 DB 路径）。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void rebuildOnStartupIfEnabled() {
        if (!rebuildOnStartup || seatMode == SeatJudgeMode.DB) {
            return;
        }
        try {
            rebuild();
        } catch (Exception | LinkageError ex) {
            log.warn("启动重建座位表失败（不影响启动，可稍后手动重建）：{}", ex.toString());
        }
    }

    /** 有效占位的 expiresAtMs：PENDING_PAYMENT 用 expires_at；其余生效状态固定 0（永不过期）。 */
    private static long effectiveExpiresAtMs(BookingDO row) {
        if (BookingConstant.BOOKING_PENDING_PAYMENT.equals(row.getBookingStatus())) {
            return row.getExpiresAt() == null ? 0L : SeatTimeUtil.toMillis(row.getExpiresAt());
        }
        return 0L;
    }

    private static int symmetricDifferenceSize(Set<String> left, Set<String> right) {
        int diff = 0;
        for (String item : left) {
            if (!right.contains(item)) {
                diff++;
            }
        }
        for (String item : right) {
            if (!left.contains(item)) {
                diff++;
            }
        }
        return diff;
    }
}
