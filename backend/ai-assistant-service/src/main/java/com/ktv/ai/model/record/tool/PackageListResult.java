package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiPackageItem;
import com.ktv.ai.model.vo.attachment.AiPackagesAttachment;

import java.util.List;

/**
 * queryPackages 返回：在售套餐按 durationMinutes 升序；
 * storeId 可选（按门店启用房型过滤，同时带 storeName 供卡片标题），roomTypeId 可选；error 非空表示查询失败。
 */
public record PackageListResult(String storeName, List<PackageItem> packages, AiToolError error) {

    public static PackageListResult failed(AiToolError error) {
        return new PackageListResult(null, List.of(), error);
    }

    public AiPackagesAttachment toAttachment() {
        if (error != null) {
            return null;
        }
        List<AiPackageItem> items = packages == null ? List.of()
                : packages.stream().map(PackageItem::toAttachmentItem).toList();
        return AiPackagesAttachment.of(storeName, items.size(), items);
    }
}
