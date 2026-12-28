package com.ktv.transaction.booking.controller;

import com.ktv.common.result.Result;
import com.ktv.transaction.booking.service.RoomRealtimeService;
import com.ktv.transaction.booking.vo.RoomRealtimeDetailVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 预约房态与时间轴接口：全店列表与单包厢详情，均只读、允许匿名访问。
 */
@RestController
@RequestMapping("/api/bookings/room-realtime")
@RequiredArgsConstructor
public class RoomRealtimeController {

    private final RoomRealtimeService roomRealtimeService;

    /** 门店全部启用包厢的实时房态与当日时间轴；一次批量取全店占用，允许匿名访问。 */
    @GetMapping
    public Result<List<RoomRealtimeVO>> listRoomRealtime(
            @RequestParam("storeId") Long storeId,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(roomRealtimeService.listRoomRealtime(storeId, date));
    }

    /** 单包厢某天的实时详情：房态、当日时间轴与建议开始时间；只读、允许匿名访问。 */
    @GetMapping("/{roomId}")
    public Result<RoomRealtimeDetailVO> getRoomRealtimeDetail(
            @PathVariable("roomId") Long roomId,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam("durationMinutes") Integer durationMinutes) {
        return Result.ok(roomRealtimeService.getRoomRealtimeDetail(roomId, date, durationMinutes));
    }
}
