package com.ktv.transaction.booking.calc;

import com.ktv.transaction.booking.record.Interval;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 算"最早几点能开始"的工具类。
 * 只回答一个问题：给定几段空闲时间，最早从哪个时间点开始，能一口气坐满套餐时长？
 * 不查库、不调远程，给什么数据就算什么。
 */
public class AvailabilityCalculator {

    /**
     * 回答一个问题：最早几点开始，才能一口气坐满套餐时长？
     * 一段一段检查空闲时间，第一段放得下的就用它最早的起点。每一段都放不下，返回 null。
     *
     * 前提：空闲时间段已经按开始时间从早到晚排好，并且互不相接。
     */
    public static LocalDateTime suggestStart(
            LocalDateTime earliestStart,      // 最早允许几点开始
            LocalDateTime latestStart,        // 最晚允许几点开始
            List<Interval> available,         // 空闲时间段，已按开始时间从早到晚排好
            int durationMinutes) {            // 要坐多久
        // 一段一段空闲地试
        for (Interval interval : available) {
            // 这段空闲的起点和终点
            LocalDateTime intervalStart = interval.start();
            LocalDateTime intervalEnd = interval.end();

            // 这段里最早能开始的时间：段的起点和"最早允许时间"，取晚的那个
            LocalDateTime candidateStart = max(earliestStart, intervalStart);
            // 已经晚于"最晚允许时间"。后面的段开始得更晚，不用再试
            if (candidateStart.isAfter(latestStart)) {
                return null;
            } else {
                // 从这个时间坐满套餐时长，没有超出这段空闲的结尾，就是它
                if (!candidateStart.plusMinutes(durationMinutes).isAfter(intervalEnd)) {
                    return candidateStart;
                }
            }
            // 这段空闲不够长，换下一段
        }
        // 每一段都放不下
        return null;
    }

    /** 两个时间取晚的那个。 */
    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }
}
