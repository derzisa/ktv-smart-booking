package com.ktv.transaction.booking.seat;

import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.order.entity.OrderDO;

import java.util.function.Supplier;

/**
 * 默认座位策略（db）：完全不碰 Redis/SeatOps，所有方法空操作或直接执行 next。
 */
public class DbSeatStrategy implements SeatStrategy {

    @Override
    public OrderDO executeCreate(BookingDO booking, Supplier<OrderDO> next) {
        return next.get();
    }

    @Override
    public String holdForAsync(BookingDO booking) {
        if (booking == null || booking.getId() == null) {
            throw new IllegalArgumentException("异步 hold 必须预生成 bookingId");
        }
        return null;
    }

    @Override
    public void confirmAfterPersist(BookingDO booking) {
    }

    @Override
    public void releaseAfterFailure(BookingDO booking) {
    }

    @Override
    public void onBookingCancelled(Long roomId, Long bookingId) {
    }

    @Override
    public void onBookingExpired(Long roomId, Long bookingId) {
    }

    @Override
    public void onBookingPaid(Long roomId, Long bookingId) {
    }

    @Override
    public SeatJudgeMode getMode() {
        return SeatJudgeMode.DB;
    }
}
