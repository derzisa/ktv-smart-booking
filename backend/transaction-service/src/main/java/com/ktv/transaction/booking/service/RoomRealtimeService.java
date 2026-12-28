package com.ktv.transaction.booking.service;

import com.ktv.transaction.booking.vo.RoomRealtimeDetailVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;

import java.time.LocalDate;
import java.util.List;

/** 房态与时间轴只读查询服务。 */
public interface RoomRealtimeService {

    /** 单包厢实时详情：房态、时间轴与建议开始时间。 */
    RoomRealtimeDetailVO getRoomRealtimeDetail(Long roomId, LocalDate date, int durationMinutes);

    /** 全店启用包厢的实时房态与时间轴。 */
    List<RoomRealtimeVO> listRoomRealtime(Long storeId, LocalDate date);
}
