package com.ktv.transaction.booking.service.impl;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.mapper.RoomBookingGuardMapper;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 预约写入事务边界：锁 Guard 行、查冲突、写 booking + order。
 * Feign 取数必须在这个方法之外完成（AGENTS §2.2）。
 */
@Service
@RequiredArgsConstructor
public class BookingTxService {

    private final BookingMapper bookingMapper;
    private final RoomBookingGuardMapper guardMapper;
    private final OrderService orderService;

    @Transactional
    public OrderDO create(BookingDO booking) {
        //1、锁定 room_booking_guard 对应 room_id
        Long roomId = booking.getRoomId();
        Long lockByRoomId = guardMapper.lockByRoomId(roomId);

        if (lockByRoomId == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        //2、查询是否冲突
        int conflictCount = bookingMapper.queryConflictCount(
                booking.getRoomId(), booking.getStartTime(), booking.getEndTime());
        //2.1、如果冲突
        if (conflictCount > 0) {
            throw new BizException(ResultCode.BOOKING_TIME_CONFLICT);
        }
        // 2.2、如果不下冲突
        //3、插入 booking
        bookingMapper.insert(booking);
        //4、插入 order 并返回 orderVO
        return orderService.createPendingOrder(booking);
    }

    @Transactional
    public void cancel(BookingDO booking) {
        //1、锁定 room_booking_guard 对应 room_id
        Long roomId = booking.getRoomId();
        Long lockByRoomId = guardMapper.lockByRoomId(roomId);

        if (lockByRoomId == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        // 2、取消预约
        int rows = bookingMapper.cancelPendingOrConfirmed(booking.getId());
        if (rows != 1) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
        // 3、取消订单
        orderService.cancelOrderByBookingId(booking.getId());
    }
}
