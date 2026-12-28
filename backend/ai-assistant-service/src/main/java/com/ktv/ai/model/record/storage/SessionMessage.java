package com.ktv.ai.model.record.storage;

/** 会话里的一条消息（role=USER/ASSISTANT）；Redis 存储 JSON 依赖组件名/顺序。 */
public record SessionMessage(String role, String content) {
}
