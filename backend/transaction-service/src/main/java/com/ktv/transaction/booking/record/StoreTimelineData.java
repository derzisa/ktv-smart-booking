package com.ktv.transaction.booking.record;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record StoreTimelineData(
        LocalDateTime displayStart,
        LocalDateTime displayEnd,
        Interval range,
        List<Interval> openSegments,
        Map<Long, List<Interval>> bookedByRoom,
        Map<Long, LocalDateTime> inUseEnds,
        Map<Long, LocalDateTime> bookedEnds) {
}
