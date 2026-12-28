package com.ktv.transaction.config;

import com.ktv.transaction.booking.lock.GuardLockStrategy;
import com.ktv.transaction.booking.lock.LockHandleResult;
import com.ktv.transaction.booking.lock.LockMode;
import com.ktv.transaction.booking.lock.LockPath;
import com.ktv.transaction.booking.lock.LockStrategy;
import com.ktv.transaction.booking.lock.RedissonLockStrategy;
import com.ktv.transaction.booking.seat.DbSeatStrategy;
import com.ktv.transaction.booking.seat.LuaSeatStrategy;
import com.ktv.transaction.booking.seat.RedisSeatDao;
import com.ktv.transaction.booking.seat.SeatJudgeMode;
import com.ktv.transaction.booking.seat.SeatOps;
import com.ktv.transaction.booking.seat.SeatStrategy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.concurrent.TimeUnit;

/**
 * 锁与座位策略装配：按 booking.lock.mode / booking.seat.mode 选择唯一生效策略。
 * 非法值回落 guard/db；redisson 模式策略缺失时 fail-open 回 MySQL Guard。
 */
@Slf4j
@Configuration
public class BookingStrategyConfig {

    @Bean
    public LockMode bookingLockMode(@Value("${booking.lock.mode:guard}") String rawMode) {
        return LockMode.normalize(rawMode);
    }

    @Bean
    @Primary
    public LockStrategy bookingLockStrategy(GuardLockStrategy guardLockStrategy,
                                            ObjectProvider<RedissonLockStrategy> redissonStrategyProvider,
                                            LockMode lockMode) {
        if (lockMode != LockMode.REDISSON) {
            return guardLockStrategy;
        }
        return roomId -> {
            long startNanos = System.nanoTime();
            RedissonLockStrategy strategy = redissonStrategyProvider.getIfAvailable();
            if (strategy == null) {
                log.warn("booking.lock.mode=redisson 但 RedissonLockStrategy 缺失，fail-open 回 MySQL Guard");
                return LockHandleResult.passed(LockPath.FAIL_OPEN,
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));
            }
            return strategy.acquire(roomId);
        };
    }

    @Bean
    public SeatStrategy bookingSeatStrategy(ObjectProvider<SeatOps> seatOpsProvider,
                                            RedisSeatDao syncService,
                                            @Value("${booking.seat.mode:db}") String rawSeatMode,
                                            @Value("${booking.seat.hold-ttl-seconds:30}") long holdTtlSeconds,
                                            @Value("${booking.persist.async-hold-ttl-seconds:60}") long asyncHoldTtlSeconds) {
        SeatJudgeMode mode = SeatJudgeMode.parse(rawSeatMode);
        if (mode == SeatJudgeMode.LUA) {
            return new LuaSeatStrategy(seatOpsProvider, syncService, holdTtlSeconds, asyncHoldTtlSeconds);
        }
        return new DbSeatStrategy();
    }
}
