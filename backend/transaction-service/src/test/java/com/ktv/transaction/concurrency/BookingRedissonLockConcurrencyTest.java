package com.ktv.transaction.concurrency;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.lock.RedissonLockStrategy;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V2 并发矩阵：真实 MySQL + 真实 Redis，开关切到 redisson。
 *
 * <p>验收口径：
 * <ul>
 *   <li>2000 个线程同房同区间，只能 1 个成功，其余全部 40901，库里只有 1 条占用；</li>
 *   <li>把 Redis 按房锁 key 清掉（模拟"Redis 说空"），Guard 冲突 SQL 仍然拒绝——Redis 不能批准预约。</li>
 * </ul>
 * 本地没起 Redis 时跳过真实锁用例（fail-open 另有用例覆盖）。
 */
@SpringBootTest(properties = "booking.lock.mode=redisson")
@DisplayName("V2 Redisson 前置竞争 2000 并发")
class BookingRedissonLockConcurrencyTest extends AbstractTransactionDbTest {

    private static final int TASKS = 2000;
    private static final int POOL_SIZE = 64;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private RedissonLockStrategy redissonLockStrategy;

    @Autowired
    private ObjectProvider<RedissonClient> redissonClientProvider;

    @Test
    @DisplayName("2000 线程同房同区间：1 成功、1999 个 40901、库里 1 条占用")
    void onlyOneOfTwoThousandWins() throws Exception {
        Assumptions.assumeTrue(redissonLockStrategy.isActive(),
                "本地 Redis(6379) 未启动，跳过真实 Redisson 并发矩阵");

        LocalDateTime start = tomorrowAt(20);
        BookingCreateDTO dto = bookingDto(start);

        ExecutorService pool = Executors.newFixedThreadPool(POOL_SIZE);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        List<ResultCode> failures = Collections.synchronizedList(new ArrayList<>());
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < TASKS; i++) {
                futures.add(pool.submit(() -> {
                    try {
                        go.await(10, TimeUnit.SECONDS);
                        bookingService.createBooking(CUSTOMER_A, dto);
                        success.incrementAndGet();
                    } catch (BizException ex) {
                        failures.add(ex.getResultCode());
                    } catch (Exception ex) {
                        failures.add(ResultCode.SYSTEM_ERROR);
                    }
                }));
            }
            go.countDown();
            for (Future<?> future : futures) {
                future.get(240, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(1, success.get(), "只能有 1 个线程创建成功");
        assertEquals(TASKS - 1, failures.size(),
                "其余线程必须全部失败；实际成功=" + success.get() + " 失败=" + failures.size());
        assertTrue(failures.stream().allMatch(code -> code == ResultCode.BOOKING_TIME_CONFLICT),
                "失败原因必须全部是 40901，实际分布=" + failureSummary(failures));
        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID),
                "数据库中该包厢只能有 1 条占用");
        assertEquals(1, count("SELECT COUNT(*) FROM orders o JOIN booking b ON b.id = o.booking_id"
                + " WHERE b.room_id = ? AND o.deleted = 0", TEST_ROOM_ID), "只能产生 1 条订单");
    }

    @Test
    @DisplayName("清掉 Redis 锁 key 也不放行：Guard 冲突 SQL 仍是最终裁决")
    void guardStillRejectsWhenRedisKeysCleared() {
        Assumptions.assumeTrue(redissonLockStrategy.isActive(),
                "本地 Redis(6379) 未启动，跳过真实 Redisson 用例");
        RedissonClient client = redissonClientProvider.getIfAvailable();
        assertTrue(client != null, "redisson 模式下 RedissonClient 必须存在");

        LocalDateTime start = tomorrowAt(21);
        bookingService.createBooking(CUSTOMER_A, bookingDto(start));

        // 模拟 Redis 侧"这间房没有占用"：锁 key 全部清掉，前置竞争失效
        client.getKeys().deleteByPattern(RedissonLockStrategy.LOCK_KEY_PREFIX + "*");

        BizException ex = assertThrows(BizException.class,
                () -> bookingService.createBooking(CUSTOMER_B, bookingDto(start)));

        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, ex.getResultCode(),
                "Redis 锁不在了也必须由 Guard 拒绝重复预约");
        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID),
                "库里仍然只能有 1 条占用");
    }

    private static BookingCreateDTO bookingDto(LocalDateTime start) {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(String.valueOf(TEST_ROOM_ID));
        dto.setSetMealId(String.valueOf(SET_MEAL_ID));
        dto.setStartTime(start);
        return dto;
    }

    private static String failureSummary(List<ResultCode> failures) {
        return failures.stream().collect(Collectors.groupingBy(Enum::name, Collectors.counting())).toString();
    }
}
