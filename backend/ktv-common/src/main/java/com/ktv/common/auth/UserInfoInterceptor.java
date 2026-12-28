package com.ktv.common.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 下游服务从网关注入的身份头还原 UserContext；无 X-Account-Id 时按匿名请求放行。
 * 头格式错误只记录 warn，不抛异常（身份头只能由网关注入）。
 */
public class UserInfoInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(UserInfoInterceptor.class);

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String accountIdRaw = request.getHeader(AuthHeaders.ACCOUNT_ID);
        if (accountIdRaw == null || accountIdRaw.isBlank()) {
            return true;
        }
        try {
            Long accountId = Long.valueOf(accountIdRaw);
            Integer role = parseInteger(request.getHeader(AuthHeaders.ROLE));
            Long storeId = parseLong(request.getHeader(AuthHeaders.STORE_ID));
            UserContext.set(new UserContext.LoginUser(
                    accountId,
                    request.getHeader(AuthHeaders.ACCOUNT_TYPE),
                    role,
                    storeId
            ));
        } catch (NumberFormatException e) {
            log.warn("身份头格式非法，按匿名请求处理");
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }

    private Integer parseInteger(String value) {
        return value == null || value.isBlank() ? null : Integer.valueOf(value);
    }

    private Long parseLong(String value) {
        return value == null || value.isBlank() ? null : Long.valueOf(value);
    }
}