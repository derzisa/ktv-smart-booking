package com.ktv.transaction.booking.calc;

import com.ktv.transaction.booking.record.Interval;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** IntervalCalculator 边界语义：相离 / 相接 / 重叠 / 包含 / 空列表 / 非法区间。 */
class IntervalCalculatorTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0);

    private static Interval at(int startHour, int endHour) {
        return new Interval(BASE.plusHours(startHour), BASE.plusHours(endHour));
    }

    @Test
    void intersectReturnsNullWhenSeparated() {
        assertNull(IntervalCalculator.intersect(at(9, 10), at(11, 12)));
    }

    @Test
    void intersectReturnsNullWhenTouching() {
        assertNull(IntervalCalculator.intersect(at(9, 10), at(10, 11)));
    }

    @Test
    void intersectReturnsOverlap() {
        assertEquals(at(10, 11), IntervalCalculator.intersect(at(9, 11), at(10, 12)));
    }

    @Test
    void intersectReturnsInnerWhenContained() {
        assertEquals(at(10, 11), IntervalCalculator.intersect(at(9, 12), at(10, 11)));
    }

    @Test
    void overlapsIsFalseForTouchingIntervals() {
        assertFalse(IntervalCalculator.overlaps(at(9, 10), at(10, 11)));
        assertTrue(IntervalCalculator.overlaps(at(9, 11), at(10, 12)));
    }

    @Test
    void mergeCombinesOverlappingAndTouchingButNotSeparated() {
        List<Interval> merged = IntervalCalculator.merge(List.of(at(12, 14), at(9, 10), at(10, 11)));
        assertEquals(List.of(at(9, 11), at(12, 14)), merged);
    }

    @Test
    void mergeDropsInvalidIntervalsAndHandlesEmptyList() {
        assertTrue(IntervalCalculator.merge(List.of()).isEmpty());
        List<Interval> merged = IntervalCalculator.merge(List.of(at(10, 10), at(11, 10)));
        assertTrue(merged.isEmpty());
    }

    @Test
    void subtractLeavesBaseUntouchedWhenOnlyTouching() {
        assertEquals(List.of(at(10, 12)),
                IntervalCalculator.subtract(List.of(at(10, 12)), List.of(at(8, 10))));
    }

    @Test
    void subtractCutsMiddleHeadAndTail() {
        assertEquals(List.of(at(9, 10), at(11, 12)),
                IntervalCalculator.subtract(List.of(at(9, 12)), List.of(at(10, 11))));
        assertEquals(List.of(at(10, 12)),
                IntervalCalculator.subtract(List.of(at(9, 12)), List.of(at(9, 10))));
        assertEquals(List.of(at(9, 11)),
                IntervalCalculator.subtract(List.of(at(9, 12)), List.of(at(11, 12))));
        assertTrue(IntervalCalculator.subtract(List.of(at(9, 12)), List.of(at(9, 12))).isEmpty());
    }

    @Test
    void clipKeepsOnlyWindowPart() {
        assertEquals(List.of(at(10, 12)),
                IntervalCalculator.clip(List.of(at(9, 13), at(12, 13)), at(10, 12)));
        assertEquals(List.of(at(10, 12)),
                IntervalCalculator.clip(List.of(at(10, 12)), at(10, 12)));
    }
}
