package com.ktv.common.web;

import com.ktv.common.auth.UserInfoInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 让 GlobalExceptionHandler / UserInfoInterceptor 免 @ComponentScan 生效：
 * 业务服务的启动类只扫描自己的包（com.ktv.store 等），扫不到 com.ktv.common。
 * 仅 Servlet Web 应用生效；非 Web 应用 / WebFlux 服务不会加载。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(RestControllerAdvice.class)
public class CommonWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    @Bean
    @ConditionalOnProperty(prefix = "ktv.auth.user-header", name = "enabled", matchIfMissing = true)
    public UserInfoInterceptor userInfoInterceptor() {
        return new UserInfoInterceptor();
    }

    @Bean
    @ConditionalOnProperty(prefix = "ktv.auth.user-header", name = "enabled", matchIfMissing = true)
    public WebMvcConfigurer userInfoInterceptorWebMvcConfigurer(UserInfoInterceptor userInfoInterceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(userInfoInterceptor)
                        .addPathPatterns("/api/**")
                        .excludePathPatterns("/v3/api-docs/**", "/swagger-ui/**");
            }
        };
    }
}