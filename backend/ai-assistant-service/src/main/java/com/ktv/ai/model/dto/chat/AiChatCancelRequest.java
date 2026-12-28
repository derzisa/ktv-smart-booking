package com.ktv.ai.model.dto.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/** POST /api/ai/chat/cancel 请求（openapi v4.4.0 AiChatCancelRequest）：turnId 必填≤64，sessionId 可选仅说明用途。 */
@Getter
@Setter
public class AiChatCancelRequest {

    @NotBlank(message = "turnId 不能为空")
    @Size(max = 64, message = "turnId 长度不能超过64")
    private String turnId;

    /** 可选：当前会话ID（仅用于说明；服务端按 customerId+turnId 绑定，不信任其内容） */
    private String sessionId;
}
