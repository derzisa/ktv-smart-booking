package com.ktv.ai.model.vo.chat;

import com.ktv.ai.model.vo.attachment.AiAttachment;
import com.ktv.ai.model.vo.proposal.AiProposal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/** POST /api/ai/chat 响应（openapi v4.4.0 AiChatResponse：proposal 确认卡 + attachments 只读结构化附件）。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiChatResponse {

    private String sessionId;

    private String reply;

    /** 本轮 prepare* 成功时的确认方案（服务端经 ToolContext collector 捕获）；否则为 null */
    private AiProposal proposal;

    /** 本轮只读工具成功产生的结构化展示数据（最多 2 张：可选 STORES + 1 张主结果卡）；无附件为 null */
    private List<AiAttachment> attachments;

    public AiChatResponse(String sessionId, String reply, AiProposal proposal) {
        this(sessionId, reply, proposal, null);
    }
}
