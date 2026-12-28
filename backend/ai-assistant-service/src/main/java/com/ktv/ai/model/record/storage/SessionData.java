package com.ktv.ai.model.record.storage;

import java.util.List;

/** Redis 中保存的会话：绑定 customerId + 最近消息列表；Redis 存储 JSON 依赖组件名/顺序。 */
public record SessionData(Long customerId, List<SessionMessage> messages) {
}
