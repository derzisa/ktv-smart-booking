package com.ktv.ai.model.vo.proposal;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 取消确认 proposal（openapi v4.4.0 AiCancelProposal）：confirmToken 由服务端生成，不进模型上下文。 */
@Getter
@Setter
public class AiCancelProposal extends AiProposal {

    public static final String TYPE_CANCEL = "CANCEL";

    private AiCancelProposalSummary summary;

    public AiCancelProposal() {
        super(TYPE_CANCEL, null, null);
    }

    public AiCancelProposal(String type, String confirmToken, LocalDateTime expiresAt, AiCancelProposalSummary summary) {
        super(type, confirmToken, expiresAt);
        this.summary = summary;
    }

    public static AiCancelProposal of(String confirmToken, LocalDateTime expiresAt, AiCancelProposalSummary summary) {
        return new AiCancelProposal(TYPE_CANCEL, confirmToken, expiresAt, summary);
    }
}
