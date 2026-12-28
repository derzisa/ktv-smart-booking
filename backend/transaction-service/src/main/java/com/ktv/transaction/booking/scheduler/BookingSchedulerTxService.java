package com.ktv.transaction.booking.scheduler;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.mapper.RoomBookingGuardMapper;
import com.ktv.transaction.device.mapper.DeviceEventMapper;
import com.ktv.transaction.order.mapper.OrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingSchedulerTxService {
    private static final String IDEMPOTENCY_PREFIX = "OPEN_DOOR:";

    private final BookingMapper bookingMapper;
    private final RoomBookingGuardMapper guardMapper;
    private final DeviceEventMapper deviceEventMapper;
    private final OrderMapper orderMapper;

    @Transactional
    public boolean expire(Long bookingId, Long roomId) {
        Long lockedRoomId = guardMapper.lockByRoomId(roomId);
        if (lockedRoomId == null) {
            log.warn("超时关单跳过：guard 不存在, bookingId={}, roomId={}", bookingId, roomId);
            return false;
        }
        if (bookingMapper.expirePending(bookingId) != 1) {
            return false;
        }
        orderMapper.closePendingOrderByBookingId(bookingId);
        return true;
    }

    @Transactional
    public boolean openDoor(Long bookingId, Long roomId) {
        if (bookingMapper.startConfirmed(bookingId) != 1) {
            return false;
        }
        try {
            deviceEventMapper.insertOpenDoorEvent(
                    IdWorker.getId(), bookingId, roomId, IDEMPOTENCY_PREFIX + bookingId);
        } catch (DuplicateKeyException ex) {
            log.info("开门事件已存在，跳过插入, bookingId={}", bookingId);
        }
        return true;
    }

    @Transactional
    public boolean complete(Long bookingId) {
        return bookingMapper.completeInUse(bookingId) == 1;
    }
}
