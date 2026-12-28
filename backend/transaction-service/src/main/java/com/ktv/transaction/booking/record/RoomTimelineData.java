package com.ktv.transaction.booking.record;

import com.ktv.transaction.booking.vo.BlockedIntervalVO;
import com.ktv.transaction.booking.vo.CurrentStatusVO;

import java.time.LocalDateTime;
import java.util.List;

public record RoomTimelineData(
        LocalDateTime displayStart,
        LocalDateTime displayEnd,
        List<BlockedIntervalVO> blockedIntervals,
        CurrentStatusVO currentStatus,
        LocalDateTime suggestedStart) {
}
