package com.ktv.transaction.booking.calc;

import com.ktv.common.exception.BizException;
import com.ktv.transaction.booking.record.Interval;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** BusinessHoursCalculator 边界语义：不跨夜 / 跨夜 / open==close 全天 / 窗口裁剪。 */
class BusinessHoursCalculatorTest {

    private static final LocalDate DAY = LocalDate.of(2026, 1, 10);
    private static final Interval FULL_DAY =
            new Interval(DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay());

    @Test
    void openSegmentsForNormalDay() {
        List<Interval> segments = BusinessHoursCalculator.openSegments(
                LocalTime.of(10, 0), LocalTime.of(22, 0), FULL_DAY);
        assertEquals(List.of(new Interval(DAY.atTime(10, 0), DAY.atTime(22, 0))), segments);
    }

    @Test
    void openSegmentsForOvernightHours() {
        List<Interval> segments = BusinessHoursCalculator.openSegments(
                LocalTime.of(22, 0), LocalTime.of(2, 0), FULL_DAY);
        assertEquals(List.of(
                new Interval(DAY.atStartOfDay(), DAY.atTime(2, 0)),
                new Interval(DAY.atTime(22, 0), DAY.plusDays(1).atStartOfDay())), segments);
    }

    @Test
    void openEqualsCloseMeansAllDay() {
        assertEquals(List.of(FULL_DAY),
                BusinessHoursCalculator.openSegments(LocalTime.of(8, 0), LocalTime.of(8, 0), FULL_DAY));
    }

    @Test
    void openSegmentsClippedToWindow() {
        Interval window = new Interval(DAY.atTime(9, 0), DAY.atTime(12, 0));
        assertEquals(List.of(new Interval(DAY.atTime(10, 0), DAY.atTime(12, 0))),
                BusinessHoursCalculator.openSegments(LocalTime.of(10, 0), LocalTime.of(22, 0), window));
    }

    @Test
    void checkInsideOpenHoursAcceptsInsideRange() {
        assertDoesNotThrow(() -> BusinessHoursCalculator.checkInsideOpenHours(
                LocalTime.of(10, 0), LocalTime.of(22, 0), DAY.atTime(10, 0), DAY.atTime(12, 0)));
        assertDoesNotThrow(() -> BusinessHoursCalculator.checkInsideOpenHours(
                LocalTime.of(22, 0), LocalTime.of(2, 0), DAY.atTime(23, 0), DAY.plusDays(1).atTime(1, 0)));
    }

    @Test
    void checkInsideOpenHoursAcceptsEarlyMorningOfOvernightHours() {
        // 凌晨 01:00 归属前一天 22:00 ~ 次日 02:00 的营业段
        assertDoesNotThrow(() -> BusinessHoursCalculator.checkInsideOpenHours(
                LocalTime.of(22, 0), LocalTime.of(2, 0), DAY.atTime(1, 0), DAY.atTime(1, 30)));
    }

    @Test
    void checkInsideOpenHoursRejectsOutsideRange() {
        assertThrows(BizException.class, () -> BusinessHoursCalculator.checkInsideOpenHours(
                LocalTime.of(10, 0), LocalTime.of(22, 0), DAY.atTime(9, 0), DAY.atTime(10, 30)));
        assertThrows(BizException.class, () -> BusinessHoursCalculator.checkInsideOpenHours(
                LocalTime.of(10, 0), LocalTime.of(22, 0), DAY.atTime(21, 0), DAY.atTime(23, 0)));
        assertThrows(BizException.class, () -> BusinessHoursCalculator.checkInsideOpenHours(
                LocalTime.of(22, 0), LocalTime.of(2, 0), DAY.atTime(3, 0), DAY.atTime(4, 0)));
    }

    @Test
    void checkInsideOpenHoursAllowsAnyRangeWhenOpenEqualsClose() {
        assertDoesNotThrow(() -> BusinessHoursCalculator.checkInsideOpenHours(
                LocalTime.of(8, 0), LocalTime.of(8, 0), DAY.atTime(3, 0), DAY.atTime(4, 0)));
    }
}
