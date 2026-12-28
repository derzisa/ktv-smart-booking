package com.ktv.transaction.concurrency;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import com.ktv.transaction.order.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 双支付并发：同一订单 2 个线程同时支付。
 * 允许两个请求都成功（已支付幂等 200），也允许一个 40902；
 * 但终态只能 PAID 一次、paid_at 不被二次改写、预约只转 CONFIRMED 一次。
 */
@DisplayName("并发：同一订单双支付幂等")
class OrderPayConcurrencyTest extends AbstractTransactionDbTest {

    @Autowired
    private OrderService orderService;

    @Test
    @DisplayName("2 线程同时支付：PAID 只写一次，paid_at 稳定")
    void concurrentPayWritesOnce() throws Exception {
        MvcResult created = createBookingViaApi(CUSTOMER_A, tomorrowAt(20));
        long bookingId = bookingIdOf(created);
        long orderId = orderIdOf(created);

        int threads = 2;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger success = new AtomicInteger();
        List<ResultCode> failures = Collections.synchronizedList(new java.util.ArrayList<>());

        try {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await(10, TimeUnit.SECONDS);
                        orderService.payOrder(CUSTOMER_A, orderId);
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
            assertTrue(done.await(30, TimeUnit.SECONDS), "并发支付超时");
        } finally {
            pool.shutdownNow();
        }

        assertTrue(success.get() >= 1, "至少一个线程支付成功");
        assertEquals(threads, success.get() + failures.size());
        assertTrue(failures.stream().allMatch(code -> code == ResultCode.STATUS_NOT_ALLOWED),
                "失败原因只能是 40902，实际=" + failures);

        assertEquals("PAID", paymentStatus(orderId));
        assertEquals("CONFIRMED", bookingStatus(bookingId));
        Timestamp paidAt = jdbc.queryForObject("SELECT paid_at FROM orders WHERE id = ?", Timestamp.class, orderId);
        assertNotNull(paidAt);

        // 第三次串行支付：幂等成功，且不重写 paid_at
        orderService.payOrder(CUSTOMER_A, orderId);
        Timestamp paidAtAgain = jdbc.queryForObject("SELECT paid_at FROM orders WHERE id = ?", Timestamp.class, orderId);
        assertEquals(paidAt.getTime(), paidAtAgain.getTime(), "paid_at 不能被二次改写");

        assertEquals(1, count("SELECT COUNT(*) FROM orders WHERE booking_id = ? AND deleted = 0", bookingId),
                "一个预约只能有一条订单");
    }
}
