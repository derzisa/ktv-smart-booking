package com.ktv.transaction.booking.persist;

import com.ktv.common.constant.BookingConstant;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.booking.service.impl.BookingTxService;
import com.ktv.transaction.booking.timeout.TimeoutMessagePublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * V4 异步落库消费端业务编排：幂等终审 + 状态收敛 + 成功后 confirm/补发超时消息/清状态。
 *
 * <p>消费端不套按房锁网关、不调 Feign：直接复用现有 {@link BookingTxService#create(BookingDO)}
 * （DB Guard 行锁 + 冲突 SQL + 写 booking/orders，核心四段零改动）。
 *
 * <p>幂等口径：先按预生成 bookingId {@code selectById}；已存在则按状态收敛；
 * 不存在才调 create；create 抛 RuntimeException（真冲突 40901 / 主键冲突 / 并发重复看到同 id）
 * 时必须再 {@code selectById} 复核——存在=幂等成功（收敛），不存在=真冲突/真异常原样抛出交 listener 分类。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingPersistService {

    private final BookingMapper bookingMapper;
    private final BookingTxService bookingTxService;
    private final BookingGateway bookingGateway;
    private final TimeoutMessagePublisher timeoutMessagePublisher;
    private final ReservationStatusStore reservationStatusStore;

    /**
     * 落库一条异步创建消息：确定业务失败抛 {@link BizException}，系统异常原样抛。
     */
    public void persist(PersistMessage message) {
        if (message == null || message.id() == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "落库消息缺少 bookingId");
        }
        BookingDO booking = message.toBookingDO();
        Long bookingId = booking.getId();

        // 1、先查是否已落库（重复消息/并发后到者）：存在直接按状态收敛，不重复写 DB
        BookingDO existing = bookingMapper.selectById(bookingId);
        if (existing != null) {
            converge(existing);
            return;
        }

        // 2、不存在：复用现有事务入口落库（Guard 行锁 + 冲突 SQL + 写 booking/orders）
        try {
            bookingTxService.create(booking);
        } catch (RuntimeException ex) {
            // 并发重复/主键冲突/冲突 SQL 看到同 id 已落库：catch 后必须再 selectById 复核——
            // 查到=幂等成功（收敛），查不到=真冲突(BizException 40901)或其他异常，交 listener 分类
            BookingDO after = bookingMapper.selectById(bookingId);
            if (after != null) {
                log.info("V4落库异常后复核已存在，按幂等收敛 bookingId={} status={} ex={}",
                        bookingId, after.getBookingStatus(), ex.toString());
                converge(after);
                return;
            }
            throw ex;
        }

        // 3、事务已提交：转正 hold（绝不 release）、补发超时关单消息、清 Redis 状态（DB 存在即 SUCCESS）
        bookingGateway.confirmAfterPersist(booking);
        timeoutMessagePublisher.publish(booking.getId(), booking.getRoomId());
        reservationStatusStore.remove(booking.getId());
        log.info("V4落库成功 bookingId={} roomId={} customerId={}",
                booking.getId(), booking.getRoomId(), booking.getCustomerId());
    }

    /**
     * 已存在预约的状态收敛（幂等补全，不重复写 DB）：
     * PENDING_PAYMENT 补 confirm + 超时消息 + remove；CANCELLED/EXPIRED 绝不 confirmHold 只 remove；
     * 其余状态只 remove。
     */
    private void converge(BookingDO existing) {
        Long bookingId = existing.getId();
        String status = existing.getBookingStatus();
        if (BookingConstant.BOOKING_PENDING_PAYMENT.equals(status)) {
            bookingGateway.confirmAfterPersist(existing);
            timeoutMessagePublisher.publish(existing.getId(), existing.getRoomId());
            reservationStatusStore.remove(bookingId);
            log.info("V4落库幂等收敛 bookingId={} status={} action=confirmHold+republishTimeout+remove",
                    bookingId, status);
        } else if (BookingConstant.BOOKING_CANCELLED.equals(status) || BookingConstant.BOOKING_EXPIRED.equals(status)) {
            // 已取消/已过期绝不 confirmHold、不发超时消息，避免把失效单重新占位；只清理状态 key
            reservationStatusStore.remove(bookingId);
            log.info("V4落库幂等收敛 bookingId={} status={} action=skipConfirm+remove", bookingId, status);
        } else {
            reservationStatusStore.remove(bookingId);
            log.info("V4落库幂等收敛 bookingId={} status={} action=removeOnly", bookingId, status);
        }
    }
}
