package com.ktv.transaction.booking.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

/** 单包厢实时房态 + 当日时间轴（列表页每个启用包厢一项，openapi 3.0.0 RoomRealtimeVO）。 */
@Getter
@Setter
public class RoomRealtimeVO {

    private Long roomId;
    private LocalDateTime displayStart;
    private LocalDateTime displayEnd;
    private List<BlockedIntervalVO> blockedIntervals;
    private CurrentStatusVO currentStatus;
}
