package com.ktv.ai.model.dto.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** POST /api/ai/chat 请求（openapi v4.4.0 AiChatRequest）。 */
@Getter
@Setter
public class AiChatRequest {

    /** 会话ID，可选；为空/不存在/已过期时由服务端新建并返回新 sessionId */
    private String sessionId;

    /**
     * 本轮对话唯一标识（可选）：用于 POST /api/ai/chat/cancel 关联；
     * trim 后空/空白按 null；trim 后长度 >64 → 40001（由 Service 校验，便于空白归一化）。
     */
    private String turnId;

    /** 用户自然语言消息：必填、trim 后非空、不超过 500 字符 */
    @NotBlank(message = "消息不能为空")
    @Size(max = 500, message = "消息长度不能超过500")
    private String message;
}
