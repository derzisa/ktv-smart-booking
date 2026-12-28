package com.ktv.ai.service.impl;

import com.ktv.ai.context.AttachmentCollector;
import com.ktv.ai.context.ProposalCollector;
import com.ktv.ai.model.dto.chat.AiChatRequest;
import com.ktv.ai.model.record.storage.SessionData;
import com.ktv.ai.model.record.storage.SessionMessage;
import com.ktv.ai.model.vo.attachment.AiAttachment;
import com.ktv.ai.model.vo.chat.AiChatResponse;
import com.ktv.ai.model.vo.proposal.AiProposal;
import com.ktv.ai.service.AiChatService;
import com.ktv.ai.storage.AiPendingActionStore;
import com.ktv.ai.storage.AiSessionStore;
import com.ktv.ai.tools.BookingAssistantTools;
import com.ktv.ai.util.AiSystemPrompt;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * AI 对话主链路实现：登录/参数 → 开关/客户端检查（50301）→ 限流（42901）→ Redis 会话（TTL 30min、绑定 customerId、
 * ≤10 条、归属不符 40302）→ 取消检查（turnId）→ ChatClient（动态 system prompt + 7 个工具 + ToolContext(customerId
 * + ProposalCollector + AttachmentCollector)）→ 写回会话 → 返回 proposal（来自 collector）与 attachments（≤2 张：
 * 可选 STORES + 1 张主结果卡）。
 *
 * <p>prepare* 工具只预检 + 写 Redis pending + 写请求内 collector；模型调用结束后从 collector 读 proposal 返回给前端，
 * confirmToken 不经过模型文本/会话；真正写操作只在 POST /api/ai/confirm 由服务端执行。
 * 只读工具成功结果只写入附件 collector（不进模型回复/会话）；失败路径不返回 proposal/attachments。
 * 模型异常/空回复统一 50301 且不写会话；日志只记异常类型与 ID，不打印 API Key / 完整 prompt / 用户消息全文。
 */
@Slf4j
@Service
public class AiChatServiceImpl implements AiChatService {

    /** 消息长度上限（与 @Size(max=500) 对齐） */
    static final int MAX_MESSAGE_LENGTH = 500;
    /** 限流：每顾客每分钟最多 10 次对话 */
    static final int RATE_LIMIT_PER_MINUTE = 10;
    /** 限流 key 前缀：完整 key = ktv:ai:rate:{customerId}:{yyyyMMddHHmm} */
    static final String RATE_KEY_PREFIX = "ktv:ai:rate:";
    /** 限流 key TTL：120 秒（覆盖跨分钟边界即可） */
    static final Duration RATE_TTL = Duration.ofSeconds(120);
    /** 对话取消标记 key 前缀：完整 key = ktv:ai:cancel:{customerId}:{turnId} */
    static final String CANCEL_KEY_PREFIX = "ktv:ai:cancel:";
    /** 对话取消标记 TTL：180 秒（覆盖最坏模型调用耗时） */
    static final Duration CANCEL_TTL = Duration.ofSeconds(180);
    /** turnId 最大长度（与 openapi AiChatRequest.turnId / AiChatCancelRequest.turnId maxLength 一致） */
    static final int MAX_TURN_ID_LENGTH = 64;
    /** 被取消时的统一回复 */
    static final String CANCEL_REPLY = "已取消";
    private static final DateTimeFormatter RATE_MINUTE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    private static final ZoneId ZONE_SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final ObjectProvider<ChatClient> aiChatClientProvider;
    private final BookingAssistantTools bookingAssistantTools;
    private final AiSessionStore aiSessionStore;
    private final AiPendingActionStore pendingActionStore;
    private final StringRedisTemplate stringRedisTemplate;
    private final boolean aiEnabled;

    public AiChatServiceImpl(ObjectProvider<ChatClient> aiChatClientProvider,
                             BookingAssistantTools bookingAssistantTools,
                             AiSessionStore aiSessionStore,
                             AiPendingActionStore pendingActionStore,
                             StringRedisTemplate stringRedisTemplate,
                             @Value("${ktv.ai.enabled:false}") boolean aiEnabled) {
        this.aiChatClientProvider = aiChatClientProvider;
        this.bookingAssistantTools = bookingAssistantTools;
        this.aiSessionStore = aiSessionStore;
        this.pendingActionStore = pendingActionStore;
        this.stringRedisTemplate = stringRedisTemplate;
        this.aiEnabled = aiEnabled;
    }

    // ===========================================================================
    // 一级方法：chat / cancel
    // ===========================================================================

    /** 处理一轮对话：校验 → 开关 → 限流 → 会话 → 取消前置检查 → 模型 → 取消后置检查 → 写会话 → 组装响应。 */
    @Override
    public AiChatResponse chat(Long customerId, AiChatRequest request) {
        ChatInput input = validateRequest(customerId, request);
        ChatClient chatClient = checkChatAvailable();
        acquireRateLimit(customerId);
        SessionContext session = resolveSession(customerId, request.getSessionId());
        // 取消前置检查：模型调用前已取消 → 不调模型、不写会话，直接返回「已取消」
        if (isCancelled(customerId, input.getTurnId())) {
            return finishCancelled(customerId, input.getTurnId(), session.getSessionId(), null);
        }
        ModelTurn turn = runModelTurn(chatClient, customerId, session, input.getMessage());
        // 取消后置检查：模型已返回、写会话前再查一次；已取消则不写会话、清理本轮 pending、丢弃 proposal/attachments
        if (isCancelled(customerId, input.getTurnId())) {
            return finishCancelled(customerId, input.getTurnId(), session.getSessionId(), turn.getProposalCollector());
        }
        saveTurn(session.getSessionId(), customerId, session.getHistory(), input.getMessage(), turn.getReply());
        return assembleResponse(session.getSessionId(), turn.getReply(), turn.getProposalCollector(),
                turn.getAttachmentCollector());
    }

    /** 写入对话取消标记（key 绑定 customerId+turnId，TTL 180s，幂等覆盖写，不消耗 chat 限流）。 */
    @Override
    public void cancel(Long customerId, String turnId) {
        if (customerId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        String normalized = normalizeTurnId(turnId);
        if (normalized == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "turnId 不能为空");
        }
        // 开关关闭时不写 Redis，与 chat 的 50301 口径一致
        if (!aiEnabled) {
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
        try {
            stringRedisTemplate.opsForValue().set(cancelKey(customerId, normalized), "1", CANCEL_TTL);
        } catch (RuntimeException ex) {
            log.warn("AI对话取消标记写入Redis异常 customerId={} turnId={}：{}",
                    customerId, normalized, ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
        log.info("AI对话取消标记已写入 customerId={} turnId={}", customerId, normalized);
    }

    // ===========================================================================
    // 二级方法：一级方法的内部实现，按所属一级方法分组；共用方法放在最先使用它的一级方法下
    // ===========================================================================

    // ------------------------------ chat ------------------------------

    /** 登录 + 参数校验（Controller 已做 @Validated，这里防御性再校验，服务可独立单测）。 */
    private static ChatInput validateRequest(Long customerId, AiChatRequest request) {
        if (customerId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        String message = request == null || request.getMessage() == null ? null : request.getMessage().trim();
        if (message == null || message.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "消息不能为空");
        }
        if (message.length() > MAX_MESSAGE_LENGTH) {
            throw new BizException(ResultCode.PARAM_ERROR, "消息长度不能超过500");
        }
        // turnId 可选：trim 后空/空白按 null；trim 后 >64 → 40001（向后兼容旧客户端）
        return new ChatInput(message, normalizeTurnId(request.getTurnId()));
    }

    /** 开关关闭或 ChatClient Bean 缺失直接 50301，不碰限流/会话/模型。 */
    private ChatClient checkChatAvailable() {
        if (!aiEnabled) {
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
        ChatClient chatClient = aiChatClientProvider.getIfAvailable();
        if (chatClient == null) {
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
        return chatClient;
    }

    /** 调用模型前限流：被限流不读/不写会话、不调模型；Redis 异常按 50301（不 fail-open）。 */
    private void acquireRateLimit(Long customerId) {
        String minute = LocalDateTime.now().format(RATE_MINUTE_FORMATTER);
        String key = RATE_KEY_PREFIX + customerId + ":" + minute;
        long count;
        try {
            Long value = stringRedisTemplate.opsForValue().increment(key);
            if (value == null) {
                throw new BizException(ResultCode.AI_UNAVAILABLE);
            }
            count = value;
            if (count == 1L) {
                stringRedisTemplate.expire(key, RATE_TTL);
            }
        } catch (BizException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            // Redis 异常 AI 直接失败（50301），不 fail-open
            log.warn("AI限流Redis异常 customerId={}：{}", customerId, ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
        if (count > RATE_LIMIT_PER_MINUTE) {
            log.warn("AI对话触发限流 customerId={} count={}", customerId, count);
            throw new BizException(ResultCode.RATE_LIMITED);
        }
    }

    /** 读取会话并校验归属：空/不存在/已过期 → 新建 UUID；存在但非本人 → 40302。 */
    private SessionContext resolveSession(Long customerId, String rawSessionId) {
        String requestedSessionId = rawSessionId == null ? null : rawSessionId.trim();
        if (requestedSessionId != null && requestedSessionId.isEmpty()) {
            requestedSessionId = null;
        }
        if (requestedSessionId == null) {
            return new SessionContext(UUID.randomUUID().toString(), List.of());
        }
        SessionData stored = loadSession(requestedSessionId);
        if (stored == null) {
            return new SessionContext(UUID.randomUUID().toString(), List.of());
        }
        if (!Objects.equals(stored.customerId(), customerId)) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        return new SessionContext(requestedSessionId,
                stored.messages() == null ? List.of() : stored.messages());
    }

    /** 调模型并校验非空回复：拼消息 → 建 collector → 调模型 → 空回复 50301 → 返回去空白回复与 collector。 */
    private ModelTurn runModelTurn(ChatClient chatClient, Long customerId, SessionContext session, String message) {
        List<Message> promptMessages = buildPromptMessages(session.getHistory(), message);
        ProposalCollector proposalCollector = new ProposalCollector();
        AttachmentCollector attachmentCollector = new AttachmentCollector();
        String reply = callModel(chatClient, promptMessages, customerId, proposalCollector, attachmentCollector);
        if (reply == null || reply.isBlank()) {
            log.warn("AI对话模型返回空回复 customerId={} sessionId={}", customerId, session.getSessionId());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
        return new ModelTurn(reply.trim(), proposalCollector, attachmentCollector);
    }

    /** 拼模型消息：历史（USER/ASSISTANT）+ 当前用户消息作为最后一条 UserMessage。 */
    private static List<Message> buildPromptMessages(List<SessionMessage> history, String message) {
        List<Message> promptMessages = new ArrayList<>();
        for (SessionMessage item : history) {
            if (item == null || item.content() == null) {
                continue;
            }
            if (AiSessionStore.ROLE_USER.equals(item.role())) {
                promptMessages.add(new UserMessage(item.content()));
            } else if (AiSessionStore.ROLE_ASSISTANT.equals(item.role())) {
                promptMessages.add(new AssistantMessage(item.content()));
            }
        }
        promptMessages.add(new UserMessage(message));
        return promptMessages;
    }

    private String callModel(ChatClient chatClient, List<Message> promptMessages, Long customerId,
                             ProposalCollector proposalCollector, AttachmentCollector attachmentCollector) {
        try {
            return chatClient.prompt()
                    .system(buildSystemPrompt(LocalDateTime.now(ZONE_SHANGHAI)))
                    .messages(promptMessages)
                    .tools(bookingAssistantTools)
                    .toolContext(Map.of(
                            BookingAssistantTools.CTX_CUSTOMER_ID, customerId,
                            BookingAssistantTools.CTX_PROPOSAL_HOLDER, proposalCollector,
                            BookingAssistantTools.CTX_ATTACHMENT_HOLDER, attachmentCollector))
                    .call()
                    .content();
        } catch (RuntimeException ex) {
            // 只记异常类型，不打印 key / 完整 prompt / 用户消息
            log.warn("AI对话模型调用失败 customerId={}：{}", customerId, ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
    }

    /** 成功后才写入会话（只存 user/assistant 文本，不存 token/pending/attachments）；store 内裁剪最近 10 条并刷新 TTL 30min。 */
    private void saveTurn(String sessionId, Long customerId, List<SessionMessage> history,
                          String message, String reply) {
        List<SessionMessage> updated = new ArrayList<>(history);
        updated.add(new SessionMessage(AiSessionStore.ROLE_USER, message));
        updated.add(new SessionMessage(AiSessionStore.ROLE_ASSISTANT, reply));
        saveSession(sessionId, customerId, updated);
    }

    /** 组装响应：proposal 只来自服务端 collector；attachments 只来自只读工具 collector（无附件返回 null）。 */
    private static AiChatResponse assembleResponse(String sessionId, String reply,
                                                   ProposalCollector proposalCollector,
                                                   AttachmentCollector attachmentCollector) {
        AiProposal proposal = proposalCollector.get();
        List<AiAttachment> attachments = attachmentCollector.list();
        if (attachments.isEmpty()) {
            attachments = null;
        }
        return new AiChatResponse(sessionId, reply, proposal, attachments);
    }

    /** 系统提示词委托 {@link AiSystemPrompt}（保留本入口供调用方与测试使用）。 */
    static String buildSystemPrompt(LocalDateTime now) {
        return AiSystemPrompt.build(now);
    }

    // ------------------------------ cancel / 取消标记 ------------------------------

    private static String normalizeTurnId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_TURN_ID_LENGTH) {
            throw new BizException(ResultCode.PARAM_ERROR, "turnId 长度不能超过64");
        }
        return trimmed;
    }

    private static String cancelKey(Long customerId, String turnId) {
        return CANCEL_KEY_PREFIX + customerId + ":" + turnId;
    }

    /** turnId 非空且已写入取消标记才视为已取消（turnId 为空不读 Redis）。 */
    private boolean isCancelled(Long customerId, String turnId) {
        return turnId != null && isTurnCancelled(customerId, turnId);
    }

    /** 检查取消标记（EXISTS）；Redis 异常按 50301（与既有 Redis 不 fail-open 口径一致）。 */
    private boolean isTurnCancelled(Long customerId, String turnId) {
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.hasKey(cancelKey(customerId, turnId)));
        } catch (RuntimeException ex) {
            log.warn("AI对话取消标记检查Redis异常 customerId={} turnId={}：{}",
                    customerId, turnId, ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
    }

    /**
     * 取消命中收尾：模型返回后命中时清理本轮 pending token（proposalCollector 非空），再清取消标记并返回「已取消」。
     */
    private AiChatResponse finishCancelled(Long customerId, String turnId, String sessionId,
                                           ProposalCollector proposalCollector) {
        if (proposalCollector != null) {
            cleanupCancelledProposal(customerId, turnId, proposalCollector);
        }
        clearCancelFlagBestEffort(customerId, turnId);
        log.info("AI对话已取消（{}） customerId={} sessionId={} turnId={}",
                proposalCollector == null ? "模型调用前" : "模型返回后", customerId, sessionId, turnId);
        return new AiChatResponse(sessionId, CANCEL_REPLY, null, null);
    }

    /** 取消命中后清理本轮已生成 pending token（best-effort：异常只 warn；不打印 token）。 */
    private void cleanupCancelledProposal(Long customerId, String turnId, ProposalCollector proposalCollector) {
        AiProposal proposal = proposalCollector.get();
        proposalCollector.clear();
        if (proposal == null || proposal.getConfirmToken() == null || proposal.getConfirmToken().isBlank()) {
            return;
        }
        try {
            pendingActionStore.delete(proposal.getConfirmToken());
        } catch (RuntimeException ex) {
            log.warn("AI对话取消清理pending失败 customerId={} turnId={}：{}",
                    customerId, turnId, ex.getClass().getSimpleName());
        }
    }

    /** 取消命中后顺手删除取消 key（可选清理，best-effort）。 */
    private void clearCancelFlagBestEffort(Long customerId, String turnId) {
        try {
            stringRedisTemplate.delete(cancelKey(customerId, turnId));
        } catch (RuntimeException ex) {
            log.warn("AI对话取消标记清理失败 customerId={} turnId={}：{}",
                    customerId, turnId, ex.getClass().getSimpleName());
        }
    }

    // ------------------------------ 会话读写 ------------------------------

    private SessionData loadSession(String sessionId) {
        try {
            return aiSessionStore.get(sessionId);
        } catch (RuntimeException ex) {
            log.warn("AI会话读取Redis异常 sessionId={}：{}", sessionId, ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
    }

    private void saveSession(String sessionId, Long customerId, List<SessionMessage> messages) {
        try {
            aiSessionStore.save(sessionId, customerId, messages);
        } catch (RuntimeException ex) {
            log.warn("AI会话写入Redis异常 customerId={} sessionId={}：{}",
                    customerId, sessionId, ex.getClass().getSimpleName());
            throw new BizException(ResultCode.AI_UNAVAILABLE);
        }
    }

    // ------------------------------ 内部类型 ------------------------------

    @Getter
    @AllArgsConstructor
    private static class ChatInput {
        private final String message;
        private final String turnId;
    }

    @Getter
    @AllArgsConstructor
    private static class SessionContext {
        private final String sessionId;
        private final List<SessionMessage> history;
    }

    @Getter
    @AllArgsConstructor
    private static class ModelTurn {
        private final String reply;
        private final ProposalCollector proposalCollector;
        private final AttachmentCollector attachmentCollector;
    }
}
