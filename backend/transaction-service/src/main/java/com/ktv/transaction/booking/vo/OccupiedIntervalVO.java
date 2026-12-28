package com.ktv.transaction.booking.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 占用区间内部 Mapper 投影（BookingMapper/XML 使用）。 */
@Getter
@Setter
public class OccupiedIntervalVO {

    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String bookingStatus; // PENDING_PAYMENT / CONFIRMED / IN_USE
}