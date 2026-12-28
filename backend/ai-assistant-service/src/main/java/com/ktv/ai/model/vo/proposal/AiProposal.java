package com.ktv.ai.model.vo.proposal;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** AI 两阶段确认 proposal（openapi v4.4.0 AiProposal，BOOK / CANCEL 二选一）。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public abstract class AiProposal {

    private String type;
    private String confirmToken;
    private LocalDateTime expiresAt;
}
