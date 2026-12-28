package com.ktv.ai.context;

import com.ktv.ai.model.vo.proposal.AiProposal;

import java.util.concurrent.atomic.AtomicReference;

/**
 * 单次 /api/ai/chat 请求内的暂存收集器，不落 Redis、不进模型。
 *
 * <p>请求内 proposal 收集器：与 customerId 一起放进 ToolContext map 传给 prepare* 工具；
 * 模型调用结束后由 AiChatServiceImpl 读取并作为 AiChatResponse.proposal 返回。
 *
 * <p>confirmToken 只在 collector / Redis pending / 响应 proposal 中出现，绝不返回给模型或写入会话。
 */
public class ProposalCollector {

    private final AtomicReference<AiProposal> proposal = new AtomicReference<>();

    public void set(AiProposal value) {
        proposal.set(value);
    }

    public AiProposal get() {
        return proposal.get();
    }

    public void clear() {
        proposal.set(null);
    }
}
