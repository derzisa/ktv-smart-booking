package com.ktv.transaction.booking.seat;

import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.order.entity.OrderDO;

import java.util.function.Supplier;

/**
 * 座位表策略：db 空操作直通，lua 原子占位后再执行写库并在结束后转正/撤销。
 */
public interface SeatStrategy {

    OrderDO executeCreate(BookingDO booking, Supplier<OrderDO> next);

    String holdForAsync(BookingDO booking);

    void confirmAfterPersist(BookingDO booking);

    void releaseAfterFailure(BookingDO booking);

    void onBookingCancelled(Long roomId, Long bookingId);

    void onBookingExpired(Long roomId, Long bookingId);

    void onBookingPaid(Long roomId, Long bookingId);

    SeatJudgeMode getMode();
}
