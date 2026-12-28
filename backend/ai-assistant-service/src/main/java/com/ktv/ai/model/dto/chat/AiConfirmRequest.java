package com.ktv.ai.model.dto.chat;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

/** POST /api/ai/confirm 请求（openapi v4.4.0 AiConfirmRequest）。 */
@Getter
@Setter
public class AiConfirmRequest {

    @NotBlank(message = "确认令牌不能为空")
    private String confirmToken;
}
