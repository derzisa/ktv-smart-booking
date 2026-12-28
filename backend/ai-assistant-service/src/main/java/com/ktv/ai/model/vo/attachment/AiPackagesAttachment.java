package com.ktv.ai.model.vo.attachment;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 附件 PACKAGES（openapi v4.4.0 AiPackagesAttachment）：queryPackages 的套餐列表（storeName 可选）。 */
@Getter
@Setter
public class AiPackagesAttachment extends AiAttachment {

    public static final String TYPE = "PACKAGES";

    private String storeName;
    private Integer total;
    private List<AiPackageItem> packages;

    public AiPackagesAttachment() {
        super(TYPE);
    }

    public AiPackagesAttachment(String type, String storeName, Integer total, List<AiPackageItem> packages) {
        super(type);
        this.storeName = storeName;
        this.total = total;
        this.packages = packages == null ? List.of() : packages;
    }

    public static AiPackagesAttachment of(String storeName, Integer total, List<AiPackageItem> packages) {
        return new AiPackagesAttachment(TYPE, storeName, total, packages);
    }
}
