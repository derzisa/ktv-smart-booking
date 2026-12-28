package com.ktv.ai.util;

import com.ktv.ai.model.record.common.Interval;
import com.ktv.ai.model.vo.client.BlockedIntervalVO;
import com.ktv.ai.model.vo.client.RoomRealtimeVO;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.ktv.common.constant.BookingConstant.CLEANING_MINUTES;
import static com.ktv.common.constant.BookingConstant.REASON_CLOSED;
import static com.ktv.common.constant.BookingConstant.REASON_OCCUPIED;

/**
 * 可约判定协作类：把全店房态按 roomId 归并，并按冲突 SQL 同口径判断某时段是否撞上封禁段。
 */
public final class RoomAvailabilityChecker {

    private RoomAvailabilityChecker() {
    }

    /** 把全店房态按 roomId 归并为封禁段列表（空项忽略；多次调用会追加，用于跨夜补拉次日时间轴）。 */
    public static void collectBlockedIntervals(Map<Long, List<BlockedIntervalVO>> target,
                                               List<RoomRealtimeVO> realtimeList) {
        if (realtimeList == null) {
            return;
        }
        for (RoomRealtimeVO vo : realtimeList) {
            if (vo == null || vo.getRoomId() == null || vo.getBlockedIntervals() == null) {
                continue;
            }
            target.computeIfAbsent(vo.getRoomId(), key -> new ArrayList<>()).addAll(vo.getBlockedIntervals());
        }
    }

    /**
     * 判断时段是否撞上封禁段，返回原因（null 表示可约）。
     *
     * <p>冲突 SQL 口径：{@code existing.start < newEnd + 3min && existing.end > newStart - 3min}；
     * listRoomRealtime 的 OCCUPIED 段已是 {@code [existing.start, existing.end + 3min)}，
     * 所以新时段尾部再加 3 分钟（{@code [newStart, newEnd + 3min)}）与 OCCUPIED 段判重叠即与 SQL 等价；
     * CLOSED 段直接按 {@code [newStart, newEnd)} 判重叠。
     */
    public static String unavailableReason(List<BlockedIntervalVO> blocked, LocalDateTime start, LocalDateTime end) {
        Interval slot = new Interval(start, end);
        Interval slotWithTail = new Interval(start, end.plusMinutes(CLEANING_MINUTES));
        for (BlockedIntervalVO item : blocked) {
            if (item == null || item.getStartTime() == null || item.getEndTime() == null) {
                continue;
            }
            Interval blockedInterval = new Interval(item.getStartTime(), item.getEndTime());
            if (REASON_OCCUPIED.equals(item.getReason())) {
                if (IntervalCalculator.overlaps(slotWithTail, blockedInterval)) {
                    return REASON_OCCUPIED;
                }
            } else if (REASON_CLOSED.equals(item.getReason())) {
                if (IntervalCalculator.overlaps(slot, blockedInterval)) {
                    return REASON_CLOSED;
                }
            } else if (IntervalCalculator.overlaps(slot, blockedInterval)) {
                return item.getReason();
            }
        }
        return null;
    }
}
