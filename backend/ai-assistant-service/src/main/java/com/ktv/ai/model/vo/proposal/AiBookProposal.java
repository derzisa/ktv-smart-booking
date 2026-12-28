package com.ktv.ai.model.vo.proposal;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 预约确认 proposal（openapi v4.4.0 AiBookProposal）：confirmToken 由服务端生成，不进模型上下文。 */
@Getter
@Setter
public class AiBookProposal extends AiProposal {

    public static final String TYPE_BOOK = "BOOK";

    private AiBookProposalSummary summary;

    public AiBookProposal() {
        super(TYPE_BOOK, null, null);
    }

    public AiBookProposal(String type, String confirmToken, LocalDateTime expiresAt, AiBookProposalSummary summary) {
        super(type, confirmToken, expiresAt);
        this.summary = summary;
    }

    public static AiBookProposal of(String confirmToken, LocalDateTime expiresAt, AiBookProposalSummary summary) {
        return new AiBookProposal(TYPE_BOOK, confirmToken, expiresAt, summary);
    }
}
