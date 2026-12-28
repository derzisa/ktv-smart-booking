package com.ktv.transaction.booking.calc;

import com.ktv.transaction.booking.record.Interval;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AvailabilityCalculatorTest {

    private static LocalDateTime t(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 11, day, hour, minute);
    }

    private static Interval at(int day, int hour, int minute, int endDay, int endHour, int endMinute) {
        return new Interval(t(day, hour, minute), t(endDay, endHour, endMinute));
    }

    @Test
    @DisplayName("空闲，从当前时刻开始")
    void freeNow_returnsEarliest() {
        List<Interval> available = List.of(at(26, 18, 41, 27, 4, 0));
        assertEquals(t(26, 18, 41),
                AvailabilityCalculator.suggestStart(t(26, 18, 41), t(26, 23, 59), available, 120));
    }

    @Test
    @DisplayName("刚结束，跳过 3 分钟打扫期")
    void justFinished_skipsCleaningBuffer() {
        List<Interval> available = List.of(
                at(26, 10, 0, 26, 16, 0),
                at(26, 18, 27, 27, 4, 0));
        assertEquals(t(26, 18, 27),
                AvailabilityCalculator.suggestStart(t(26, 18, 24), t(26, 23, 59), available, 120));
    }

    @Test
    @DisplayName("空档不足套餐时长，跳到下一段")
    void gapTooShort_skipsToNextSegment() {
        List<Interval> available = List.of(
                at(26, 10, 0, 26, 17, 0),
                at(26, 19, 3, 27, 4, 0));
        assertEquals(t(26, 19, 3),
                AvailabilityCalculator.suggestStart(t(26, 16, 33), t(26, 23, 59), available, 120));
    }

    @Test
    @DisplayName("1 小时 45 分空档放不下 2 小时")
    void oneHour45minGap_cannotFitTwoHours() {
        List<Interval> available = List.of(
                at(26, 10, 0, 26, 17, 0),
                at(26, 18, 45, 27, 4, 0));
        assertEquals(t(26, 18, 45),
                AvailabilityCalculator.suggestStart(t(26, 16, 33), t(26, 23, 59), available, 120));
    }

    @Test
    @DisplayName("正好贴边结束 -> 允许")
    void exactFit_returnsStart() {
        List<Interval> available = List.of(at(26, 10, 0, 26, 12, 0));
        assertEquals(t(26, 10, 0),
                AvailabilityCalculator.suggestStart(t(26, 10, 0), t(26, 23, 59), available, 120));
    }

    @Test
    @DisplayName("所有段都放不下 -> null")
    void nothingFits_returnsNull() {
        List<Interval> available = List.of(at(26, 10, 0, 26, 11, 0));
        assertNull(AvailabilityCalculator.suggestStart(t(26, 10, 0), t(26, 23, 59), available, 120));
    }

    @Test
    @DisplayName("候选起点超过 latestStart -> null")
    void startBeyondLatest_returnsNull() {
        List<Interval> available = List.of(at(27, 3, 3, 27, 4, 0));
        assertNull(AvailabilityCalculator.suggestStart(t(26, 23, 0), t(26, 23, 59), available, 60));
    }

    @Test
    @DisplayName("跨午夜套餐结束合法")
    void crossingMidnightEnd_allowed() {
        List<Interval> available = List.of(at(26, 21, 0, 27, 4, 0));
        assertEquals(t(26, 21, 0),
                AvailabilityCalculator.suggestStart(t(26, 21, 0), t(26, 23, 59), available, 240));
    }
}