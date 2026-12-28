package com.ktv.transaction.booking.record;

import java.time.LocalDateTime;

public record TimelineWindow(LocalDateTime displayStart, LocalDateTime displayEnd, Interval range) {
}
