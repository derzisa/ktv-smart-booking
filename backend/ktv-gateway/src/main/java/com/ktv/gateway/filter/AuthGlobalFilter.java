package com.ktv.gateway.filter;

import com.ktv.common.auth.AuthHeaders;
import com.ktv.common.auth.JwtUtil;
import com.ktv.common.enums.AccountType;
import com.ktv.gateway.config.AuthProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 网关统一鉴权：网关是身份的唯一来源，下游服务只认这里写回的身份头。
 * <p>一次请求做五件事：
 * ① 无条件删除客户端自带的四个身份头（防伪造）
 * ② 白名单命中 → 匿名放行（此时头已被清空，不会把假身份带进下游）
 * ③ 未命中 → 要求 Authorization: Bearer &lt;jwt&gt;
 * ④ 验签：过期 → 40102；伪造 / 畸形 → 40101
 * ⑤ 员工路径再判一次 STAFF，最后把 claims 写回可信身份头
 * <p>为什么必须先删头：任何客户端都能自己构造 X-Account-Id，
 * 而 transaction-service 只读头、不验签。网关不先撕掉，等于给下游开后门。
 * <p>WebFlux 环境，只用响应式类型，不引入 MVC 类；reject() 因此不能走 @RestControllerAdvice。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthGlobalFilter implements GlobalFilter, Ordered {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private final JwtUtil jwtUtil;
    private final AuthProperties authProperties;

    /**
     * 鉴权主流程，七步顺序固定，不能调换。
     * <p>1. 撕掉客户端自带的身份头（X-Account-Id / Type / Role / Store-Id）
     * <p>   1.1 无条件删，白名单路径也一样——否则匿名请求会带着伪造身份进下游。
     * <p>   1.2 WebFlux 的 request / exchange 不可变，只能 mutate 出新对象往下传；
     *       后续所有步骤都基于 cleanedExchange，不再碰原始 exchange。
     * <p>2. 取 path / method，判白名单：命中则匿名放行（此时头已清空）。
     * <p>3. 取 Authorization：缺失或不是 Bearer 前缀 → 40101。
     * <p>4. 验签，从 JWT 解析 Claims：
     * <p>   4.1 过期 → 40102；伪造 / 畸形（含空串）→ 40101。
     * <p>   4.2 catch 顺序固定：ExpiredJwtException 是子类，必须先 catch，
     *       否则过期被父类 JwtException 吞掉，前端收不到 40102 的专属提示。
     * <p>5. 判 STAFF 限制：/api/staff 前缀、路径含 /manage、store 域写操作 → 必须 STAFF，否则 40301。
     * <p>   5.1 这层只判"是不是员工"，不判"是不是这家店的"。
     *       数据范围由服务层的 resolveStoreScope 负责——网关不掌握门店业务数据。
     * <p>6. 写回可信身份头：accountType / role / storeId 非 null 才写。
     * <p>   6.1 顾客 token 没有 role / storeId，写空串会让下游 Integer.valueOf("") 抛异常；
     *       不写即可，下游读到 null 按匿名处理。
     * <p>7. 转发：基于 cleanedExchange 换上盖章后的 request。
     * <p>   7.1 不能用原始 exchange——那会把刚删掉的假头又带回来。
     */
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // 步骤 1：撕头 + 建 cleanedExchange（细节见方法注释 1.1 / 1.2）
        ServerHttpRequest cleanedRequest = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(AuthHeaders.ACCOUNT_ID);
                    headers.remove(AuthHeaders.ACCOUNT_TYPE);
                    headers.remove(AuthHeaders.ROLE);
                    headers.remove(AuthHeaders.STORE_ID);
                })
                .build();
        ServerWebExchange cleanedExchange = exchange.mutate().request(cleanedRequest).build();

        // 步骤 2：白名单匿名放行
        String path = cleanedRequest.getURI().getPath();
        String method = cleanedRequest.getMethod().name();
        boolean excluded = isExcluded(method, path);
        // 访问日志：入口行（同步段，响应前打印）；不含 token / 手机号
        log.info("access {} {} whitelist={}", method, path, excluded);
        if (excluded) {
            log.info("access {} {} -> identity=-", method, path);
            return chain.filter(cleanedExchange);
        }

        // 步骤 3：Authorization 必须是 Bearer <jwt>
        String authorization = cleanedRequest.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            return reject(cleanedExchange, HttpStatus.UNAUTHORIZED, 40101, "未登录或 token 无效");
        }

        // 步骤 4：验签（catch 顺序见方法注释 4.2）
        Claims claims;
        try {
            claims = jwtUtil.parse(authorization.substring(BEARER_PREFIX.length()));
        } catch (ExpiredJwtException e) {
            return reject(cleanedExchange, HttpStatus.UNAUTHORIZED, 40102, "token 已过期");
        } catch (JwtException | IllegalArgumentException e) {
            return reject(cleanedExchange, HttpStatus.UNAUTHORIZED, 40101, "未登录或 token 无效");
        }

        // 步骤 5：STAFF 限制（只判身份类型，不判门店范围）
        String accountType = claims.get("accountType", String.class);
        if ((requiresStaff(path) || isStoreWrite(method, path))
                && !AccountType.STAFF.getType().equals(accountType)) {
            return reject(cleanedExchange, HttpStatus.FORBIDDEN, 40301, "无权限");
        }

        // 步骤 6：盖章——把 claims 写回身份头（null 不写，见方法注释 6.1）
        ServerHttpRequest authedRequest = cleanedRequest.mutate()
                .headers(headers -> {
                    headers.set(AuthHeaders.ACCOUNT_ID, claims.getSubject());
                    if (accountType != null) {
                        headers.set(AuthHeaders.ACCOUNT_TYPE, accountType);
                    }
                    Object role = claims.get("role");
                    if (role != null) {
                        headers.set(AuthHeaders.ROLE, String.valueOf(role));
                    }
                    Object storeId = claims.get("storeId");
                    if (storeId != null) {
                        headers.set(AuthHeaders.STORE_ID, String.valueOf(storeId));
                    }
                })
                .build();
        // 步骤 7：转发盖章后的 exchange（日志在同步段，转发前打印，不含 token/手机号）
        log.info("access {} {} -> identity={} accountType={} role={} storeId={}",
                method, path, claims.getSubject(), accountType, claims.get("role"), claims.get("storeId"));
        return chain.filter(cleanedExchange.mutate().request(authedRequest).build());
    }

    /**
     * -100 保证在路由转发之前执行：验签和身份写回必须在请求到达下游服务前完成。
     */
    @Override
    public int getOrder() {
        return -100;
    }

    /**
     * 白名单规则格式："METHOD PATH"，例如 "GET /api/rooms/**"；METHOD 为 * 表示任意方法。
     * 格式不合法（没有空格）的规则会被静默跳过——排障时先检查这一项。
     */
    private boolean isExcluded(String method, String path) {
        for (String rule : authProperties.getExcludePaths()) {
            String trimmed = rule == null ? "" : rule.trim();
            int separator = trimmed.indexOf(' ');
            if (separator <= 0) {
                continue;
            }
            String allowedMethod = trimmed.substring(0, separator).trim();
            String pattern = trimmed.substring(separator + 1).trim();
            boolean methodMatches = "*".equals(allowedMethod) || allowedMethod.equalsIgnoreCase(method);
            if (methodMatches && MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 哪些路径必须是员工账号：/api/staff 前缀，或路径里含 /manage。
     * 注意 contains 是子串匹配，不是前缀——将来若新增 /api/rooms/manager-notes
     * 之类路径会被误判为管理端，届时要改成更精确的规则。
     */
    private boolean requiresStaff(String path) {
        return path.equals("/api/staff")
                || path.startsWith("/api/staff/")
                || path.contains("/manage");
    }

    /**
     * store 域写接口：非 GET 必须是员工；GET 由白名单放行匿名浏览。
     * 这里只判"是不是员工"，不判"是不是这家店的"——门店数据范围属于服务层职责。
     */
    private boolean isStoreWrite(String method, String path) {
        if ("GET".equalsIgnoreCase(method)) {
            return false;
        }
        return hasPathPrefix(path, "/api/stores")
                || hasPathPrefix(path, "/api/room-types")
                || hasPathPrefix(path, "/api/rooms")
                || hasPathPrefix(path, "/api/packages")
                || hasPathPrefix(path, "/api/business-hours");
    }

    /**
     * 分段前缀匹配：/api/rooms 匹配自身和 /api/rooms/1，但不匹配 /api/roomsEx。
     * 不能用 path.startsWith(prefix)，那会把相邻路径也算进来。
     */
    private boolean hasPathPrefix(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    /**
     * WebFlux 下没有 MVC 的 @RestControllerAdvice，鉴权失败只能自己写响应体。
     * 格式与 Result 一致（三字段），HTTP 状态用真实值，前端可统一按 code 处理。
     */
    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, int code, String message) {
        // 拒绝日志：同步段（方法入口），响应写出前打印
        log.info("access {} {} -> REJECTED code={}",
                exchange.getRequest().getMethod().name(), exchange.getRequest().getURI().getPath(), code);
        byte[] body = ("{\"code\":" + code + ",\"message\":\"" + message + "\",\"data\":null}")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return exchange.getResponse().writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(body)));
    }
}