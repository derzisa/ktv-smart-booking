package com.ktv.ai.service;

import com.ktv.ai.model.dto.chat.AiChatRequest;
import com.ktv.ai.model.vo.chat.AiChatResponse;

/**
 * AI 智能预约助手对话服务（对话与对话取消）。
 */
public interface AiChatService {

    /**
     * 处理一轮对话：登录校验 → 参数校验 → 开关/客户端检查（50301）→ 限流（42901）→ 会话读取/归属校验（40302）
     * → 取消检查（turnId 非空且已取消则不调模型、不写会话，直接返回「已取消」）→ ChatClient
     * → 模型返回后写会话前再检查取消（已取消则不写会话、清理本轮 pending token、丢弃 proposal/attachments，返回「已取消」）
     * → 未取消则写回会话并返回 {sessionId, reply, proposal, attachments}。
     *
     * @param customerId 当前登录顾客ID（来自 UserContext，不接受前端传入）
     * @param request    对话请求（sessionId 可选 + turnId 可选 + message）
     * @return 会话ID、回复文本、proposal 与 attachments（取消时为「已取消」且后两者为 null）
     */
    AiChatResponse chat(Long customerId, AiChatRequest request);

    /**
     * 写入对话取消标记（前端点「停止」时调用）：key = {@code ktv:ai:cancel:{customerId}:{turnId}}，TTL 180s；
     * 幂等、不消耗 chat 限流；开关关闭或 Redis 异常 → 50301。
     *
     * @param customerId 当前登录顾客ID（来自 UserContext）
     * @param turnId     本轮对话唯一标识（必填，trim 后 1~64 字符）
     */
    void cancel(Long customerId, String turnId);
}
