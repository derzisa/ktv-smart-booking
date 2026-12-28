package com.ktv.transaction.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * V3 座位表脚本配置：把 classpath 下的 Lua 脚本加载成 {@link DefaultRedisScript}。
 *
 * <p>只做脚本对象装配，不重复造 Redis 连接池：连接由 Spring Boot 自动配置的
 * {@code StringRedisTemplate} 提供（spring-boot-starter-data-redis）。
 * 脚本加载失败直接抛异常，属于打包/配置错误，启动时暴露比运行时静默失败好。
 */
@Configuration
public class LuaScriptConfig {

    /** lua 模式原子检查 + 占位脚本 */
    @Bean
    public DefaultRedisScript<Long> seatHoldScript() {
        return script("lua/seat_hold.lua");
    }

    /** 撤销 hold 脚本 */
    @Bean
    public DefaultRedisScript<Long> seatReleaseHoldScript() {
        return script("lua/seat_release_hold.lua");
    }

    /** hold 转正式占位脚本 */
    @Bean
    public DefaultRedisScript<Long> seatConfirmHoldScript() {
        return script("lua/seat_confirm_hold.lua");
    }

    private static DefaultRedisScript<Long> script(String classpath) {
        try {
            String text = new String(new ClassPathResource(classpath).getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
            return new DefaultRedisScript<>(text, Long.class);
        } catch (IOException ex) {
            throw new IllegalStateException("加载 Lua 脚本失败：" + classpath, ex);
        }
    }
}
