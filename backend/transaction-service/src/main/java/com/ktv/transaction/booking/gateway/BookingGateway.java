package com.ktv.transaction.booking.gateway;

import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.lock.LockMode;
import com.ktv.transaction.booking.lock.LockStrategy;
import com.ktv.transaction.booking.persist.BookingPersistPublisher;
import com.ktv.transaction.booking.persist.PersistMode;
import com.ktv.transaction.booking.persist.PersistPublishResult;
import com.ktv.transaction.booking.persist.ReservationStatusStore;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.record.PersistMessage;
import com.ktv.transaction.booking.seat.SeatStrategy;
import com.ktv.transaction.booking.service.impl.BookingTxService;
import com.ktv.transaction.booking.timeout.TimeoutMessagePublisher;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.order.entity.OrderDO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * 预约写链路唯一技术网关：V4 async 分流、座位策略包锁策略包事务、超时 MQ 发布与耗时日志；
 * 同时暴露取消与落库/失败/过期/支付收尾钩子，业务层与 persist/timeout/scheduler 只依赖本类。
 */
@Slf4j
@Service
public class BookingGateway {

    private final SeatStrategy seatStrategy;
    private final LockStrategy lockStrategy;
    private final LockMode lockMode;
    private final BookingTxService bookingTxService;
    private final BookingPersistPublisher bookingPersistPublisher;
    private final ReservationStatusStore reservationStatusStore;
    private final TimeoutMessagePublisher timeoutMessagePublisher;
    private final PersistMode persistMode;
    private final boolean persistMqEnabled;

    public BookingGateway(SeatStrategy seatStrategy,
                          LockStrategy lockStrategy,
                          LockMode lockMode,
                          @Lazy BookingTxService bookingTxService,
                          BookingPersistPublisher bookingPersistPublisher,
                          ReservationStatusStore reservationStatusStore,
                          TimeoutMessagePublisher timeoutMessagePublisher,
                          @Value("${booking.persist.mode:sync}") String rawPersistMode,
                          @Value("${booking.persist.mq.enabled:false}") boolean persistMqEnabled) {
        this.seatStrategy = seatStrategy;
        this.lockStrategy = lockStrategy;
        this.lockMode = lockMode;
        this.bookingTxService = bookingTxService;
        this.bookingPersistPublisher = bookingPersistPublisher;
        this.reservationStatusStore = reservationStatusStore;
        this.timeoutMessagePublisher = timeoutMessagePublisher;
        this.persistMode = PersistMode.parse(rawPersistMode);
        this.persistMqEnabled = persistMqEnabled;
    }

    /** 创建预约：async+MQ 可用时返回 202 受理结果，否则或回落时走同步落库返回 200。 */
    public BookingCreateResult create(BookingDO booking) {
        if (persistMode == PersistMode.ASYNC && persistMqEnabled) {
            String holdId = seatStrategy.holdForAsync(booking);
            if (holdId != null) {
                Long bookingId = booking.getId();
                reservationStatusStore.markPending(bookingId, booking.getCustomerId());
                PersistPublishResult publishResult = bookingPersistPublisher.publishAndAwait(PersistMessage.from(booking));
                if (publishResult == PersistPublishResult.ACKED || publishResult == PersistPublishResult.UNKNOWN) {
                    return BookingCreateResult.accepted(String.valueOf(bookingId));
                }
                log.warn("V4异步落库消息发布失败，释放hold并回落sync bookingId={} roomId={}",
                        bookingId, booking.getRoomId());
                seatStrategy.releaseAfterFailure(booking);
                reservationStatusStore.remove(bookingId);
            }
        }
        OrderDO pendingOrder = createSync(booking);
        return BookingCreateResult.sync(assembleVO(booking, pendingOrder));
    }

    /** 取消预约：事务取消预约/订单后清座位占位。 */
    public void cancel(BookingDO booking) {
        bookingTxService.cancel(booking);
        seatStrategy.onBookingCancelled(booking.getRoomId(), booking.getId());
    }

    /** 异步落库成功后转正 hold。 */
    public void confirmAfterPersist(BookingDO booking) {
        seatStrategy.confirmAfterPersist(booking);
    }

    /** 异步创建确定失败后释放 hold。 */
    public void releaseAfterFailure(BookingDO booking) {
        seatStrategy.releaseAfterFailure(booking);
    }

    /** 超时关单成功后移除座位占位。 */
    public void onBookingExpired(Long roomId, Long bookingId) {
        seatStrategy.onBookingExpired(roomId, bookingId);
    }

    /** 支付成功后刷新座位占位过期时间。 */
    public void onBookingPaid(Long roomId, Long bookingId) {
        seatStrategy.onBookingPaid(roomId, bookingId);
    }

    /** 同步落库：座位策略包住按房锁策略包住 DB 事务，成功后发超时 MQ。 */
    private OrderDO createSync(BookingDO booking) {
        Long roomId = booking.getRoomId();
        long txStartNanos = System.nanoTime();
        boolean success = false;
        try {
            // 座位层（db 直通 / lua 占位+转正）包住锁层（guard 直通 / redisson tryLock）包住 DB 写库
            OrderDO order = seatStrategy.executeCreate(booking,
                    () -> lockStrategy.execute(roomId, () -> bookingTxService.create(booking)));
            // 发布时机：座位层（Lua hold 已转正）+ 锁层 + DB 事务全部成功后，才发延迟消息；
            // 不能放进 bookingTxService.create 内，避免 DB 回滚后仍发出消息。
            try {
                timeoutMessagePublisher.publish(booking.getId(), roomId);
            } catch (Exception | LinkageError ex) {
                // 发布失败只记 ERROR，绝不影响下单返回；过期单仍由 30s 扫描兜底
                log.error("预约成功但超时关单MQ消息发布失败，由30s扫描兜底 roomId={} bookingId={}：{}",
                        roomId, booking.getId(), ex.toString());
            }
            success = true;
            return order;
        } finally {
            log.info("预约创建耗时 roomId={} lockMode={} seatMode={} txMillis={} success={}",
                    roomId, lockMode.logValue(), seatStrategy.getMode().logValue(),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - txStartNanos), success);
        }
    }

    private BookingCreatedVO assembleVO(BookingDO booking, OrderDO order) {
        return BookingCreatedVO.builder()
                .bookingId(booking.getId())
                .bookingNo(booking.getBookingNo())
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .bookingStatus(booking.getBookingStatus())
                .paymentStatus(order.getPaymentStatus())
                .startTime(booking.getStartTime())
                .endTime(booking.getEndTime())
                .expiresAt(booking.getExpiresAt())
                .payableAmount(order.getPayableAmount())
                .build();
    }
}
