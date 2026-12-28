package com.ktv.ai.model.vo.attachment;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 附件 STORES（openapi v4.4.0 AiStoresAttachment）：searchStores 的门店列表（带 total/truncated；附件 hint 恒为 null）。 */
@Getter
@Setter
public class AiStoresAttachment extends AiAttachment {

    public static final String TYPE = "STORES";

    private List<AiStoreItem> stores;
    private Integer total;
    private Boolean truncated;
    private String hint;

    public AiStoresAttachment() {
        super(TYPE);
    }

    public AiStoresAttachment(String type, List<AiStoreItem> stores, Integer total, Boolean truncated, String hint) {
        super(type);
        this.stores = stores == null ? List.of() : stores;
        this.total = total;
        this.truncated = truncated;
        this.hint = hint;
    }

    public static AiStoresAttachment of(List<AiStoreItem> stores, Integer total, Boolean truncated, String hint) {
        return new AiStoresAttachment(TYPE, stores, total, truncated, hint);
    }

    public static AiStoresAttachment single(AiStoreItem store) {
        return new AiStoresAttachment(TYPE, store == null ? List.of() : List.of(store), 1, false, null);
    }
}
