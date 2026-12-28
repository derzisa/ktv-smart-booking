package com.ktv.transaction.concurrency;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.seat.RedisSeatKeys;
import com.ktv.transaction.booking.seat.RedisSeatDao;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * V3 lua 模式 2000 同房同区间并发矩阵（真实 MySQL + 真实 Redis）：
 * Lua 先裁并占位，1 成功 + 1999×40901；DB 1 条 booking + 1 条 order；无 hold 残留。
 */
@SpringBootTest(properties = "booking.seat.mode=lua")
@DisplayName("V3 lua 模式 2000 并发")
class SeatAllocationLuaConcurrencyTest extends AbstractTransactionDbTest {

    private static final int TASKS = 2000;
    private static final int POOL_SIZE = 64;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private RedisSeatDao syncService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void cleanRedis() {
        redisTemplate.delete(List.of(RedisSeatKeys.bookedKey(TEST_ROOM_ID), RedisSeatKeys.holdKey(TEST_ROOM_ID)));
    }

    @Test
    @DisplayName("2000 线程同房同区间：1 成功、1999 个 40901、DB 零重叠、hold 清空")
    void onlyOneOfTwoThousandWins() throws Exception {
        // 先用一次读探测 Redis 是否可用；不可用则跳过（本地 CI 无 Redis 时不误报）
        boolean redisUp;
        try {
            redisUp = redisTemplate.hasKey(RedisSeatKeys.bookedKey(TEST_ROOM_ID)) != null;
        } catch (Exception ex) {
            redisUp = false;
        }
        Assumptions.assumeTrue(redisUp, "本地 Redis(6379) 未启动，跳过 lua 并发矩阵");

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
        assertEquals(TASKS - 1, failures.size());
        assertTrue(failures.stream().allMatch(code -> code == ResultCode.BOOKING_TIME_CONFLICT),
                "失败原因必须全部是 40901，实际分布=" + failureSummary(failures));
        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID));
        assertEquals(1, count("SELECT COUNT(*) FROM orders o JOIN booking b ON b.id = o.booking_id"
                + " WHERE b.room_id = ? AND o.deleted = 0", TEST_ROOM_ID));
        // 胜者转正后：正式占位 1 条，hold 清空
        Set<String> seats = syncService.readSeatMembers(RedisSeatKeys.bookedKey(TEST_ROOM_ID));
        assertEquals(1, seats.size());
        Set<String> holds = redisTemplate.opsForZSet().range(RedisSeatKeys.holdKey(TEST_ROOM_ID), 0, -1);
        assertTrue(holds == null || holds.isEmpty(), "并发结束后不得残留 hold");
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
