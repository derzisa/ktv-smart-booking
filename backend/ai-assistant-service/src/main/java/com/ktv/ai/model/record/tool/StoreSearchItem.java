package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiStoreItem;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalTime;

/** searchStores 返回的门店项（工具 JSON schema 依赖组件名/顺序/注解）。 */
public record StoreSearchItem(
        @JsonSerialize(using = ToStringSerializer.class) Long id,
        String name,
        String city,
        String district,
        String address,
        String contactNumber,
        LocalTime openTime,
        LocalTime closeTime,
        String status) {

    public AiStoreItem toAttachmentItem() {
        return new AiStoreItem(id, name, city, district, address, contactNumber, openTime, closeTime, status);
    }
}
