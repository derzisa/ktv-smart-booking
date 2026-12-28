package com.ktv.transaction.booking.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 单包厢实时详情：RoomRealtimeVO 基础上多返回日期与建议开始时间（openapi 3.0.0 RoomRealtimeDetailVO）。 */
@Getter
@Setter
public class RoomRealtimeDetailVO {

    private Long roomId;
    private LocalDate date;
    private LocalDateTime displayStart;
    private LocalDateTime displayEnd;
    private List<BlockedIntervalVO> blockedIntervals;
    private CurrentStatusVO currentStatus;
    private LocalDateTime suggestedStartTime;
}
