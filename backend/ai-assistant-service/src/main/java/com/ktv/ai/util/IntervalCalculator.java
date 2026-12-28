package com.ktv.ai.util;

import com.ktv.ai.model.record.common.Interval;

/**
 * 预约区间纯函数：重叠判断（首尾相接不算重叠）。
 */
public final class IntervalCalculator {

    private IntervalCalculator() {
    }

    /** 是否真正重叠；首尾相接不算重叠。 */
    public static boolean overlaps(Interval left, Interval right) {
        return left.start().isBefore(right.end()) && right.start().isBefore(left.end());
    }
}
