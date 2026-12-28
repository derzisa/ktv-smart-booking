package com.ktv.transaction.booking.calc;

import com.ktv.transaction.booking.record.Interval;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 预约区间纯函数：相交、重叠判断、合并、相减、裁剪。
 * <p>不读库、不调远程、无状态；方法体从 BookingServiceImpl 原样搬移，只改可见性与调用前缀。
 */
public final class IntervalCalculator {

    private IntervalCalculator() {
    }

    /** 两区间交集；不相交或仅首尾相接返回 null。 */
    public static Interval intersect(Interval left, Interval right) {
        LocalDateTime start = laterOf(left.start(), right.start());
        LocalDateTime end = earlierOf(left.end(), right.end());
        return start.isBefore(end) ? new Interval(start, end) : null;
    }

    /** 是否真正重叠；首尾相接不算重叠。 */
    public static boolean overlaps(Interval left, Interval right) {
        return left.start().isBefore(right.end()) && right.start().isBefore(left.end());
    }

    /**
     * 按开始时间排序后合并重叠或相接的区间，返回合并结果。
     * <p>调用方保证 start / end 非 null；非法区间（start >= end）会被丢弃。
     */
    public static List<Interval> merge(List<Interval> intervals) {
        // 先按开始时间排序：合并的前提是"挨着的段排在一起"，乱序就没法判断相邻
        List<Interval> sorted = new ArrayList<>(intervals);
        sorted.sort(Comparator.comparing(Interval::start));
        // merged：合并结果容器
        List<Interval> merged = new ArrayList<>();
        for (Interval interval : sorted) {
            // 非法区间（start >= end，零长度或倒挂）直接丢弃，不参与合并
            if (!interval.start().isBefore(interval.end())) {
                continue;
            }
            // 第一个有效区间：直接作为合并结果的开头
            if (merged.isEmpty()) {
                merged.add(interval);
                continue;
            }
            // last：结果里最后一段（已合并过），新区间只可能和它相邻/重叠
            Interval last = merged.get(merged.size() - 1);
            // 新区间的开始 <= 上一段的结束：重叠或首尾相接（[9,10)+[10,11) 应合成一段）
            if (!interval.start().isAfter(last.end())) {
                // 合并：起点沿用上一段，终点取两者中较晚的
                merged.set(merged.size() - 1,
                        new Interval(last.start(), laterOf(last.end(), interval.end())));
            } else {
                // 和上一段完全分离：另起一段
                merged.add(interval);
            }
        }
        return merged;
    }

    /**
     * 区间相减：从 bases 中扣掉 cuts（cuts 先合并），返回已排序合并的剩余区间。
     * <p>边界约定：首尾相接不算重叠，不会切出零长度区间。
     */
    public static List<Interval> subtract(List<Interval> bases, List<Interval> cuts) {
        List<Interval> remaining = new ArrayList<>(bases);
        for (Interval cut : merge(cuts)) {
            List<Interval> next = new ArrayList<>();
            for (Interval base : remaining) {
                if (!overlaps(base, cut)) {
                    next.add(base);
                    continue;
                }
                if (base.start().isBefore(cut.start())) {
                    next.add(new Interval(base.start(), cut.start()));
                }
                if (cut.end().isBefore(base.end())) {
                    next.add(new Interval(cut.end(), base.end()));
                }
            }
            remaining = next;
        }
        return merge(remaining);
    }

    /** 把区间列表裁剪到窗口内；完全落在窗口外的区间丢弃。 */
    public static List<Interval> clip(List<Interval> intervals, Interval window) {
        List<Interval> clipped = new ArrayList<>();
        for (Interval interval : intervals) {
            Interval overlap = intersect(interval, window);
            if (overlap != null) {
                clipped.add(overlap);
            }
        }
        return clipped;
    }

    private static LocalDateTime laterOf(LocalDateTime left, LocalDateTime right) {
        return left.isAfter(right) ? left : right;
    }

    private static LocalDateTime earlierOf(LocalDateTime left, LocalDateTime right) {
        return left.isBefore(right) ? left : right;
    }
}
