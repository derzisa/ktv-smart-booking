package com.ktv.transaction.booking.calc;

import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.record.Interval;
import com.ktv.transaction.booking.record.IntervalWithReason;
import com.ktv.transaction.booking.record.RoomTimelineData;
import com.ktv.transaction.booking.record.StoreTimelineData;
import com.ktv.transaction.booking.record.TimelineWindow;
import com.ktv.transaction.booking.vo.BlockedIntervalVO;
import com.ktv.transaction.booking.vo.CurrentStatusVO;
import com.ktv.transaction.booking.vo.OccupiedIntervalVO;
import com.ktv.transaction.booking.vo.RoomRealtimeDetailVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.ktv.common.constant.BookingConstant.BOOKING_CONFIRMED;
import static com.ktv.common.constant.BookingConstant.BOOKING_IN_USE;
import static com.ktv.common.constant.BookingConstant.CLEANING_MINUTES;
import static com.ktv.common.constant.BookingConstant.HALF_HOUR_MINUTES;
import static com.ktv.common.constant.BookingConstant.REASON_CLOSED;
import static com.ktv.common.constant.BookingConstant.REASON_OCCUPIED;
import static com.ktv.common.constant.BookingConstant.ROOM_STATUS_BOOKED;
import static com.ktv.common.constant.BookingConstant.ROOM_STATUS_FREE;
import static com.ktv.common.constant.BookingConstant.ROOM_STATUS_IN_USE;

/**
 * 房态与时间轴纯计算：时间窗口、营业段、占用裁剪、封禁段合并和 VO 组装。
 * 不读库、不调远程、无 Spring 依赖；同一时间窗口口径在 store/room 两条查询路径共用。
 */
public final class RoomTimelineAssembler {

    private RoomTimelineAssembler() {
    }

    /** 统一到分钟精度，避免同一请求内 now 的秒级差异导致时间轴错位。 */
    public static LocalDateTime nowWithoutSeconds() {
        return LocalDateTime.now().withSecond(0).withNano(0);
    }

    /** 今天从当前时刻向下取整到半小时起画 24 小时；其他日期从 00:00 起画。 */
    public static TimelineWindow displayWindow(LocalDate date, LocalDateTime now) {
        boolean today = date.equals(now.toLocalDate());
        LocalDateTime displayStart = today ? roundDownToHalfHour(now) : date.atStartOfDay();
        LocalDateTime displayEnd = displayStart.plusHours(24);
        return new TimelineWindow(displayStart, displayEnd, new Interval(displayStart, displayEnd));
    }

    /** 全店占用批量查询窗口：24 小时时间轴之外再把"当前时刻"并入，供房态判断使用。 */
    public static Interval storeQueryRange(TimelineWindow window, LocalDateTime now) {
        LocalDateTime batchStart = window.displayStart().isBefore(now) ? window.displayStart() : now;
        LocalDateTime batchEnd = window.displayEnd().isAfter(now) ? window.displayEnd() : now;
        return new Interval(batchStart, batchEnd);
    }

    /** 单房占用查询窗口：右端多留一个套餐时长，避免时间轴末尾开始的预约漏查跨日占用。 */
    public static Interval roomCalcRange(TimelineWindow window, int durationMinutes) {
        return new Interval(window.displayStart(), window.displayEnd().plusMinutes(durationMinutes));
    }

    /** 把全店占用行汇总成每个包厢的占用段、使用中结束时间和已预订结束时间。 */
    public static StoreTimelineData getStoreTimelineData(TimelineWindow window, LocalDateTime now,
                                                         StoreReadDTO store, List<BookingDO> occupiedRows) {
        List<Interval> openSegments = BusinessHoursCalculator.openSegments(
                store.getOpenTime(), store.getCloseTime(), window.range());
        Map<Long, List<Interval>> bookedByRoom = new HashMap<>();
        Map<Long, LocalDateTime> inUseEnds = new HashMap<>();
        Map<Long, LocalDateTime> bookedEnds = new HashMap<>();
        for (BookingDO occupied : occupiedRows) {
            bookedByRoom.computeIfAbsent(occupied.getRoomId(), key -> new ArrayList<>())
                    .add(new Interval(occupied.getStartTime(),
                            occupied.getEndTime().plusMinutes(CLEANING_MINUTES)));
            if (occupied.getStartTime() == null || occupied.getEndTime() == null
                    || !occupied.getStartTime().isBefore(now) || !occupied.getEndTime().isAfter(now)) {
                continue;
            }
            if (BOOKING_IN_USE.equals(occupied.getBookingStatus())) {
                inUseEnds.merge(occupied.getRoomId(), occupied.getEndTime(), RoomTimelineAssembler::later);
            } else if (BOOKING_CONFIRMED.equals(occupied.getBookingStatus())) {
                bookedEnds.merge(occupied.getRoomId(), occupied.getEndTime(), RoomTimelineAssembler::later);
            }
        }
        return new StoreTimelineData(window.displayStart(), window.displayEnd(), window.range(),
                openSegments, bookedByRoom, inUseEnds, bookedEnds);
    }

    /** 单房占用行加上清洁缓冲并合并相邻/重叠段。 */
    public static List<Interval> bookedWithCleaning(List<OccupiedIntervalVO> occupiedRows) {
        List<Interval> booked = new ArrayList<>();
        for (OccupiedIntervalVO occupied : occupiedRows) {
            booked.add(new Interval(occupied.getStartTime(),
                    occupied.getEndTime().plusMinutes(CLEANING_MINUTES)));
        }
        return IntervalCalculator.merge(booked);
    }

    /** 从跨过当前时刻的占用行里取"使用中/已预订"各自最晚结束时间。 */
    public static CurrentStatusVO currentStatus(List<OccupiedIntervalVO> currentRows, LocalDateTime now) {
        LocalDateTime inUseEnd = null;
        LocalDateTime bookedEnd = null;
        for (OccupiedIntervalVO occupied : currentRows) {
            if (occupied.getStartTime() == null || occupied.getEndTime() == null
                    || !occupied.getStartTime().isBefore(now) || !occupied.getEndTime().isAfter(now)) {
                continue;
            }
            if (BOOKING_IN_USE.equals(occupied.getBookingStatus())) {
                inUseEnd = latestSoFar(inUseEnd, occupied.getEndTime());
            } else if (BOOKING_CONFIRMED.equals(occupied.getBookingStatus())) {
                bookedEnd = latestSoFar(bookedEnd, occupied.getEndTime());
            }
        }
        return pickCurrentRoomStatus(inUseEnd, bookedEnd);
    }

    /** 计算单房封禁段、当前房态和推荐开始时间。 */
    public static RoomTimelineData getRoomTimelineData(TimelineWindow window, LocalDate date,
                                                       LocalDateTime now, int durationMinutes,
                                                       StoreReadDTO store, List<Interval> bookedWithCleaning,
                                                       CurrentStatusVO currentStatus) {
        Interval calcRange = roomCalcRange(window, durationMinutes);
        List<Interval> openSegments = BusinessHoursCalculator.openSegments(
                store.getOpenTime(), store.getCloseTime(), calcRange);
        List<BlockedIntervalVO> blockedIntervals = buildBlockedIntervals(
                openSegments, IntervalCalculator.clip(bookedWithCleaning, window.range()), window.range());
        boolean today = date.equals(now.toLocalDate());
        LocalDateTime earliest = today ? now : window.displayStart();
        LocalDateTime latest = date.atTime(23, 59);
        LocalDateTime suggestedStart = AvailabilityCalculator.suggestStart(
                earliest, latest, IntervalCalculator.subtract(openSegments, bookedWithCleaning), durationMinutes);
        return new RoomTimelineData(window.displayStart(), window.displayEnd(),
                blockedIntervals, currentStatus, suggestedStart);
    }

    /** 组装全店房态列表中的一条。 */
    public static RoomRealtimeVO assembleVO(RoomReadDTO room, StoreTimelineData storeData) {
        List<Interval> bookedIntervals = IntervalCalculator.merge(
                storeData.bookedByRoom().getOrDefault(room.getId(), List.of()));
        List<BlockedIntervalVO> blockedIntervals = buildBlockedIntervals(
                storeData.openSegments(), bookedIntervals, storeData.range());
        CurrentStatusVO currentStatus = pickCurrentRoomStatus(
                storeData.inUseEnds().get(room.getId()), storeData.bookedEnds().get(room.getId()));
        RoomRealtimeVO vo = new RoomRealtimeVO();
        vo.setRoomId(room.getId());
        vo.setDisplayStart(storeData.displayStart());
        vo.setDisplayEnd(storeData.displayEnd());
        vo.setBlockedIntervals(blockedIntervals);
        vo.setCurrentStatus(currentStatus);
        return vo;
    }

    /** 组装单房实时详情。 */
    public static RoomRealtimeDetailVO assembleVO(Long roomId, LocalDate date, RoomTimelineData roomData) {
        RoomRealtimeDetailVO vo = new RoomRealtimeDetailVO();
        vo.setRoomId(roomId);
        vo.setDate(date);
        vo.setDisplayStart(roomData.displayStart());
        vo.setDisplayEnd(roomData.displayEnd());
        vo.setBlockedIntervals(roomData.blockedIntervals());
        vo.setCurrentStatus(roomData.currentStatus());
        vo.setSuggestedStartTime(roomData.suggestedStart());
        return vo;
    }

    /**
     * 封禁段 = 闭店段（范围减去营业段）+ 落在营业段内的占用；相邻同因合并，
     * 重叠段中只要含占用就按 OCCUPIED，相邻但原因不同保留两段。
     */
    public static List<BlockedIntervalVO> buildBlockedIntervals(
            List<Interval> openSegments, List<Interval> bookedWithCleaning, Interval range) {
        List<IntervalWithReason> unmerged = new ArrayList<>();
        for (Interval closed : IntervalCalculator.subtract(List.of(range), openSegments)) {
            unmerged.add(new IntervalWithReason(closed, REASON_CLOSED));
        }
        for (Interval occupied : bookedWithCleaning) {
            for (Interval open : openSegments) {
                Interval overlap = IntervalCalculator.intersect(occupied, open);
                if (overlap != null) {
                    unmerged.add(new IntervalWithReason(overlap, REASON_OCCUPIED));
                }
            }
        }
        unmerged.sort(Comparator.comparing(piece -> piece.interval().start()));
        List<IntervalWithReason> merged = new ArrayList<>();
        for (IntervalWithReason piece : unmerged) {
            if (merged.isEmpty()) {
                merged.add(piece);
                continue;
            }
            IntervalWithReason last = merged.get(merged.size() - 1);
            if (piece.interval().start().isBefore(last.interval().end())) {
                String reason = REASON_OCCUPIED.equals(last.reason())
                        || REASON_OCCUPIED.equals(piece.reason()) ? REASON_OCCUPIED : last.reason();
                merged.set(merged.size() - 1, new IntervalWithReason(
                        new Interval(last.interval().start(),
                                later(last.interval().end(), piece.interval().end())), reason));
            } else if (piece.interval().start().equals(last.interval().end())
                    && piece.reason().equals(last.reason())) {
                merged.set(merged.size() - 1, new IntervalWithReason(
                        new Interval(last.interval().start(), piece.interval().end()), last.reason()));
            } else {
                merged.add(piece);
            }
        }
        return merged.stream().map(piece -> {
            BlockedIntervalVO vo = new BlockedIntervalVO();
            vo.setStartTime(piece.interval().start());
            vo.setEndTime(piece.interval().end());
            vo.setReason(piece.reason());
            return vo;
        }).toList();
    }

    /** 使用中 > 已预订 > 空闲。 */
    public static CurrentStatusVO pickCurrentRoomStatus(LocalDateTime inUseEnd, LocalDateTime bookedEnd) {
        CurrentStatusVO status = new CurrentStatusVO();
        if (inUseEnd != null) {
            status.setStatus(ROOM_STATUS_IN_USE);
            status.setEndsAt(inUseEnd);
        } else if (bookedEnd != null) {
            status.setStatus(ROOM_STATUS_BOOKED);
            status.setEndsAt(bookedEnd);
        } else {
            status.setStatus(ROOM_STATUS_FREE);
        }
        return status;
    }

    public static LocalDateTime roundDownToHalfHour(LocalDateTime time) {
        return time.withMinute(time.getMinute() / HALF_HOUR_MINUTES * HALF_HOUR_MINUTES)
                .withSecond(0).withNano(0);
    }

    public static LocalDateTime later(LocalDateTime left, LocalDateTime right) {
        return left.isAfter(right) ? left : right;
    }

    public static LocalDateTime latestSoFar(LocalDateTime current, LocalDateTime candidate) {
        return current == null || candidate.isAfter(current) ? candidate : current;
    }
}
