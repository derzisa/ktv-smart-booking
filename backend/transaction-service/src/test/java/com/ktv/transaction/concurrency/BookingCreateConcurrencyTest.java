package com.ktv.transaction.concurrency;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 双卖并发：同一包厢同一开始时间，20 个线程同时创建，恰好 1 个成功，其余 40901。
 * 不用测试级事务；每个线程走真实的 @Transactional + Guard 行锁 + 真实 MySQL。
 */
@DisplayName("并发：同一区间 20 线程双卖")
class BookingCreateConcurrencyTest extends AbstractTransactionDbTest {

    private static final int THREADS = 20;

    @Autowired
    private BookingService bookingService;

    @Test
    @DisplayName("20 线程同时下单：1 成功 + 19 个 40901，库里只有 1 条占用")
    void concurrentCreateAllowsOnlyOne() throws Exception {
        LocalDateTime start = tomorrowAt(20);
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(start);

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(THREADS);
        AtomicInteger success = new AtomicInteger();
        List<ResultCode> failures = Collections.synchronizedList(new java.util.ArrayList<>());

        try {
            for (int i = 0; i < THREADS; i++) {
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await(10, TimeUnit.SECONDS);
                        bookingService.createBooking(CUSTOMER_A, dto);
                        success.incrementAndGet();
                    } catch (BizException ex) {
                        failures.add(ex.getResultCode());
                    } catch (Exception ex) {
                        failures.add(ResultCode.SYSTEM_ERROR);
                    } finally {
                        done.countDown();
                    }
                });
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS), "线程未全部就绪");
            go.countDown();
            assertTrue(done.await(60, TimeUnit.SECONDS), "并发创建超时");
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, success.get(), "只能有 1 个线程创建成功");
        assertEquals(THREADS - 1, failures.size(), "其余线程必须全部失败");
        assertTrue(failures.stream().allMatch(code -> code == ResultCode.BOOKING_TIME_CONFLICT),
                "失败原因必须全部是 40901，实际=" + failures);

        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID),
                "数据库中该包厢只能有 1 条占用");
        assertEquals(1, count("SELECT COUNT(*) FROM orders o JOIN booking b ON b.id = o.booking_id"
                + " WHERE b.room_id = ? AND o.deleted = 0", TEST_ROOM_ID),
                "只能产生 1 条订单");
    }
}
