package com.ktv.transaction.booking.service.impl;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.calc.RoomTimelineAssembler;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.record.Interval;
import com.ktv.transaction.booking.record.RoomTimelineData;
import com.ktv.transaction.booking.record.StoreTimelineData;
import com.ktv.transaction.booking.record.TimelineWindow;
import com.ktv.transaction.booking.service.RoomRealtimeService;
import com.ktv.transaction.booking.vo.CurrentStatusVO;
import com.ktv.transaction.booking.vo.RoomRealtimeDetailVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;
import com.ktv.transaction.client.RoomReadClient;
import com.ktv.transaction.client.StoreReadClient;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static com.ktv.common.constant.BookingConstant.MAX_BOOKING_DAYS_AHEAD;
import static com.ktv.common.constant.BookingConstant.MAX_QUERY_DURATION_MINUTES;
import static com.ktv.common.constant.BookingConstant.ROOM_ENABLED;
import static com.ktv.common.constant.BookingConstant.TIMELINE_ROOM_PAGE_SIZE;

/**
 * 房态与时间轴查询：从门店服务/预约库取数，纯计算与 VO 组装委托 {@link RoomTimelineAssembler}。
 */
@Service
@RequiredArgsConstructor
public class RoomRealtimeServiceImpl implements RoomRealtimeService {

    private final StoreReadClient storeReadClient;
    private final RoomReadClient roomReadClient;
    private final BookingMapper bookingMapper;

    @Override
    public List<RoomRealtimeVO> listRoomRealtime(Long storeId, LocalDate date) {
        LocalDateTime now = RoomTimelineAssembler.nowWithoutSeconds();
        checkStoreAndDate(storeId, date, now);
        StoreReadDTO store = getStoreWithHours(storeId);
        List<RoomReadDTO> rooms = getEnabledRooms(storeId);
        StoreTimelineData storeData = getStoreTimelineData(date, now, store);
        return rooms.stream().map(room -> RoomTimelineAssembler.assembleVO(room, storeData)).toList();
    }

    @Override
    public RoomRealtimeDetailVO getRoomRealtimeDetail(Long roomId, LocalDate date, int durationMinutes) {
        LocalDateTime now = RoomTimelineAssembler.nowWithoutSeconds();
        checkDateAndDuration(date, durationMinutes, now);
        RoomReadDTO room = getEnabledRoom(roomId);
        StoreReadDTO store = getStoreWithHours(room.getStoreId());
        RoomTimelineData roomData = getRoomTimelineData(room, store, date, now, durationMinutes);
        return RoomTimelineAssembler.assembleVO(roomId, date, roomData);
    }

    private void checkStoreAndDate(Long storeId, LocalDate date, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (storeId == null || date == null || date.isBefore(today)
                || date.isAfter(today.plusDays(MAX_BOOKING_DAYS_AHEAD))) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
    }

    private void checkDateAndDuration(LocalDate date, int durationMinutes, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (date == null || date.isBefore(today)
                || date.isAfter(today.plusDays(MAX_BOOKING_DAYS_AHEAD))
                || durationMinutes <= 0 || durationMinutes > MAX_QUERY_DURATION_MINUTES) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
    }

    /** 门店必须存在且配置了营业时间；404/40401 由 FeignErrorDecoder 统一映射。 */
    private StoreReadDTO getStoreWithHours(Long storeId) {
        StoreReadDTO store = storeReadClient.requireById(storeId);
        if (store.getOpenTime() == null || store.getCloseTime() == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "门店营业时间缺失");
        }
        return store;
    }

    private List<RoomReadDTO> getEnabledRooms(Long storeId) {
        PageResult<RoomReadDTO> roomPage = roomReadClient.requirePage(
                storeId, 1, TIMELINE_ROOM_PAGE_SIZE, null, ROOM_ENABLED, null);
        List<RoomReadDTO> records = roomPage.getRecords() == null ? List.of() : roomPage.getRecords();
        return records.stream().filter(room -> ROOM_ENABLED.equals(room.getStatus())).toList();
    }

    private StoreTimelineData getStoreTimelineData(LocalDate date, LocalDateTime now, StoreReadDTO store) {
        TimelineWindow window = RoomTimelineAssembler.displayWindow(date, now);
        Interval queryRange = RoomTimelineAssembler.storeQueryRange(window, now);
        List<BookingDO> occupiedRows = bookingMapper.queryOccupiedByStoreAndWindow(
                store.getId(), queryRange.start(), queryRange.end());
        return RoomTimelineAssembler.getStoreTimelineData(window, now, store, occupiedRows);
    }

    private RoomReadDTO getEnabledRoom(Long roomId) {
        RoomReadDTO room = roomReadClient.requireById(roomId);
        if (!ROOM_ENABLED.equals(room.getStatus())) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
        return room;
    }

    private RoomTimelineData getRoomTimelineData(RoomReadDTO room, StoreReadDTO store, LocalDate date,
                                                 LocalDateTime now, int durationMinutes) {
        TimelineWindow window = RoomTimelineAssembler.displayWindow(date, now);
        Interval calcRange = RoomTimelineAssembler.roomCalcRange(window, durationMinutes);
        List<Interval> bookedWithCleaning = getBookedIntervalsWithCleaning(room.getId(), calcRange);
        CurrentStatusVO currentStatus = getCurrentRoomStatus(room.getId(), now);
        return RoomTimelineAssembler.getRoomTimelineData(window, date, now, durationMinutes,
                store, bookedWithCleaning, currentStatus);
    }

    private List<Interval> getBookedIntervalsWithCleaning(Long roomId, Interval range) {
        return RoomTimelineAssembler.bookedWithCleaning(
                bookingMapper.queryOccupiedByRoomAndWindow(roomId, range.start(), range.end()));
    }

    private CurrentStatusVO getCurrentRoomStatus(Long roomId, LocalDateTime now) {
        return RoomTimelineAssembler.currentStatus(
                bookingMapper.queryOccupiedByRoomAndWindow(roomId, now, now), now);
    }
}
