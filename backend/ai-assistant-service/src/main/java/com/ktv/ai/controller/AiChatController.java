package com.ktv.ai.controller;

import com.ktv.ai.model.dto.chat.AiChatCancelRequest;
import com.ktv.ai.model.dto.chat.AiChatRequest;
import com.ktv.ai.model.vo.chat.AiChatResponse;
import com.ktv.ai.service.AiChatService;
import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 智能预约助手对话接口（对话与对话取消）：
 * POST /api/ai/chat 与 POST /api/ai/chat/cancel，均必须登录（网关已验签，这里防御性判空）。
 * <p>开关关闭/模型异常/Redis 异常 50301，限流 42901，会话越权 40302；取消接口不消耗限流。
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AiChatController {

    private final AiChatService aiChatService;

    @PostMapping("/chat")
    public Result<AiChatResponse> chat(@Validated @RequestBody AiChatRequest request) {
        // customerId 只取网关验签后的 UserContext，不接受请求体传入
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(aiChatService.chat(loginUser.id(), request));
    }

    @PostMapping("/chat/cancel")
    public Result<Void> cancel(@Validated @RequestBody AiChatCancelRequest request) {
        // 取消 key 绑定 customerId+turnId，不信任请求体 sessionId
        UserContext.LoginUser loginUser = requireLogin();
        aiChatService.cancel(loginUser.id(), request.getTurnId());
        return Result.ok();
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
