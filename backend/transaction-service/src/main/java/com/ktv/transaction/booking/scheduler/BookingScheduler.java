package com.ktv.transaction.booking.scheduler;

import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.mapper.BookingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Function;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookingScheduler {

    private final BookingMapper bookingMapper;
    private final BookingSchedulerTxService txService;
    private final BookingGateway bookingGateway;

    @Scheduled(fixedDelay = 30_000)
    public void scanTimeoutBookings() {
        List<BookingDO> candidates = bookingMapper.selectTimeoutCandidates();
        // 超时关单事务成功后，由调用方收尾移除 V3 座位表占位（sql 模式空操作）
        int[] counts = process(candidates, booking -> {
            boolean expired = txService.expire(booking.getId(), booking.getRoomId());
            if (expired) {
                bookingGateway.onBookingExpired(booking.getRoomId(), booking.getId());
            }
            return expired;
        });
        log.info("超时关单扫描完成: processed={}, skipped={}", counts[0], counts[1]);
    }

    @Scheduled(fixedDelay = 30_000)
    public void scanStartBookings() {
        List<BookingDO> candidates = bookingMapper.selectStartCandidates();
        int[] counts = process(candidates, booking -> txService.openDoor(booking.getId(), booking.getRoomId()));
        log.info("到点开门扫描完成: processed={}, skipped={}", counts[0], counts[1]);
    }

    @Scheduled(fixedDelay = 60_000)
    public void scanEndBookings() {
        List<BookingDO> candidates = bookingMapper.selectEndCandidates();
        int[] counts = process(candidates, booking -> txService.complete(booking.getId()));
        log.info("到点完成扫描完成: processed={}, skipped={}", counts[0], counts[1]);
    }

    private int[] process(List<BookingDO> candidates, Function<BookingDO, Boolean> handler) {
        int processed = 0;
        int skipped = 0;
        for (BookingDO candidate : candidates) {
            try {
                if (Boolean.TRUE.equals(handler.apply(candidate))) {
                    processed++;
                } else {
                    skipped++;
                }
            } catch (Exception ex) {
                skipped++;
                log.warn("调度任务单条处理失败, bookingId={}", candidate.getId(), ex);
            }
        }
        return new int[]{processed, skipped};
    }
}
