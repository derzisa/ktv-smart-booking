package com.ktv.ai.controller;

import com.ktv.ai.model.dto.chat.AiConfirmRequest;
import com.ktv.ai.service.AiConfirmService;
import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 两阶段确认接口：POST /api/ai/confirm，必须登录。
 * <p>BOOK 透传 200 BookingCreatedVO / 202 BookingCreationAcceptedVO；CANCEL 返回 200 data=null；
 * 失效/重复 40903、他人 token 40302、开关关闭/Redis 异常 50301、现有业务异常原样抛出。
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiConfirmController {

    private final AiConfirmService aiConfirmService;

    @PostMapping("/confirm")
    public ResponseEntity<Result<?>> confirm(@Validated @RequestBody AiConfirmRequest request) {
        // customerId 只取网关验签后的 UserContext，不接受请求体传入
        UserContext.LoginUser loginUser = requireLogin();
        return aiConfirmService.confirm(loginUser.id(), request);
    }

    private static UserContext.LoginUser requireLogin() {
        // 身份由网关验签后通过 X-Account-Id 注入；直连时的空身份做防御性 401
        UserContext.LoginUser loginUser = UserContext.get();
        if (loginUser == null || loginUser.id() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return loginUser;
    }
}
