package com.ktv.transaction.config;

import lombok.extern.slf4j.Slf4j;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * V2 预约按房锁用的 Redisson 客户端。只在 {@code booking.lock.mode=redisson} 时创建；
 * 默认 guard 模式完全不建客户端、不连 Redis。
 *
 * <p>Redis 只做前置竞争，不是权威数据源：启动时连不上就返回 null（Spring 记为 NullBean），
 * 调用方用 ObjectProvider 判空后 fail-open 回 MySQL Guard，服务照常启动。
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "booking.lock.mode", havingValue = "redisson")
public class RedissonLockConfig {

    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient(
            @Value("${spring.data.redis.host:127.0.0.1}") String host,
            @Value("${spring.data.redis.port:6379}") int port) {
        Config config = new Config();
        config.useSingleServer()
                .setAddress("redis://" + host + ":" + port)
                .setConnectTimeout(500)
                .setTimeout(1000)
                .setRetryAttempts(0)
                .setConnectionMinimumIdleSize(1)
                .setConnectionPoolSize(8);
        try {
            RedissonClient client = Redisson.create(config);
            log.info("Redisson 已连接 {}:{}，预约按房锁启用（DB 仍是权威）", host, port);
            return client;
        } catch (Exception | LinkageError ex) {
            // LinkageError 兜住依赖冲突（例如 Netty 版本不匹配），同样按"Redis 不可用"降级
            log.warn("Redis({}:{}) 不可用，预约链路 fail-open 回 MySQL Guard：{}", host, port, ex.toString());
            return null;
        }
    }
}
