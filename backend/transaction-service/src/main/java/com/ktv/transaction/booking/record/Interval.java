package com.ktv.transaction.booking.record;

import java.time.LocalDateTime;

public record Interval(LocalDateTime start, LocalDateTime end) {
}
