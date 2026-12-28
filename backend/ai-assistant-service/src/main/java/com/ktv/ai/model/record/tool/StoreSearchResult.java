package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiStoreItem;
import com.ktv.ai.model.vo.attachment.AiStoresAttachment;

import java.util.List;

/**
 * searchStores 返回：内部一次拉取 50 条并全部返回；
 * total/truncated/hint 仅给模型（附件 STORES 的 hint 恒为 null）；error 非空表示查询失败。
 */
public record StoreSearchResult(
        List<StoreSearchItem> stores,
        Integer total,
        boolean truncated,
        String hint,
        AiToolError error) {

    public static StoreSearchResult failed(AiToolError error) {
        return new StoreSearchResult(List.of(), 0, false, null, error);
    }

    /** 成功时生成附件 STORES（hint 恒 null，只读卡片不暴露内部提示）；error 时返回 null（失败不写附件）。 */
    public AiStoresAttachment toAttachment() {
        if (error != null) {
            return null;
        }
        List<AiStoreItem> items = stores == null ? List.of()
                : stores.stream().map(StoreSearchItem::toAttachmentItem).toList();
        return AiStoresAttachment.of(items, total, truncated, null);
    }
}
