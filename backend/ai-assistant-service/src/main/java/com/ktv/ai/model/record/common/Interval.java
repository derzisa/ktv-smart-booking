package com.ktv.ai.model.record.common;

import java.time.LocalDateTime;

/** 预约区间值对象（start/end）。 */
public record Interval(LocalDateTime start, LocalDateTime end) {
}
