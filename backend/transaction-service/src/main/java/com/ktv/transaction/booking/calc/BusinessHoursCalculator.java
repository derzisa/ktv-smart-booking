package com.ktv.transaction.booking.calc;

import com.ktv.common.exception.BizException;
import com.ktv.transaction.booking.record.Interval;
import com.ktv.common.exception.ResultCode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 营业时间纯计算：展开给定范围内的营业段（openSegments），校验预约区间是否完全在营业时间内（checkInsideOpenHours）。
 * 约定：open == close 视为 24 小时营业；close < open 视为跨夜营业（关门在次日）。openTime/closeTime 由调用方保证非 null。
 */
public final class BusinessHoursCalculator {

    private BusinessHoursCalculator() {
    }

    /**
     * 把 [range] 内每天的营业时间展开并裁剪到 range，返回已排序、已合并的营业段；空列表表示全程闭店。
     * 从 range 开始前一天展开：range 左端凌晨可能属于前一天的跨夜营业段，不从前一天算会漏掉。
     */
    public static List<Interval> openSegments(LocalTime openTime, LocalTime closeTime, Interval range) {
        if (openTime.equals(closeTime)) {
            return List.of(range);
        }
        List<Interval> segments = new ArrayList<>();
        LocalDate currentDay = range.start().toLocalDate().minusDays(1);
        LocalDate windowEndDay = range.end().toLocalDate();
        while (!currentDay.isAfter(windowEndDay)) {
            LocalDateTime open = currentDay.atTime(openTime);
            // close 早于 open 表示跨夜，关门时间落在次日
            LocalDateTime close = openTime.isBefore(closeTime)
                    ? currentDay.atTime(closeTime)
                    : currentDay.plusDays(1).atTime(closeTime);
            Interval overlap = IntervalCalculator.intersect(new Interval(open, close), range);
            if (overlap != null) {
                segments.add(overlap);
            }
            currentDay = currentDay.plusDays(1);
        }
        // 跨夜营业会按天切成相邻段，合并后再返回
        return IntervalCalculator.merge(segments);
    }

    /** 校验 [startTime, endTime) 是否完全落在开始时间所属的营业段内；不在则抛 40905（STORE_NOT_OPEN）。 */
    public static void checkInsideOpenHours(LocalTime openTime, LocalTime closeTime,
                                            LocalDateTime startTime, LocalDateTime endTime) {
        if (openTime.equals(closeTime)) {
            return;
        }
        LocalDateTime segmentStart;
        LocalDateTime segmentEnd;
        if (openTime.isBefore(closeTime)) {
            segmentStart = startTime.toLocalDate().atTime(openTime);
            segmentEnd = startTime.toLocalDate().atTime(closeTime);
        } else if (!startTime.toLocalTime().isBefore(openTime)) {
            // 跨夜且开始时间在开门之后：营业段跨到次日 close
            segmentStart = startTime.toLocalDate().atTime(openTime);
            segmentEnd = startTime.toLocalDate().plusDays(1).atTime(closeTime);
        } else if (startTime.toLocalTime().isBefore(closeTime)) {
            // 跨夜且开始时间在凌晨：营业段从前一天 open 开始
            segmentStart = startTime.toLocalDate().minusDays(1).atTime(openTime);
            segmentEnd = startTime.toLocalDate().atTime(closeTime);
        } else {
            // 跨夜且开始时间在 close 到 open 之间：闭店时段
            throw new BizException(ResultCode.STORE_NOT_OPEN);
        }
        if (startTime.isBefore(segmentStart) || endTime.isAfter(segmentEnd)) {
            throw new BizException(ResultCode.STORE_NOT_OPEN);
        }
    }
}
