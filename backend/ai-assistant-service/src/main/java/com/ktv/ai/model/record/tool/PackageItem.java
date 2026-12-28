package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.attachment.AiPackageItem;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.util.List;

/** queryPackages 返回的套餐项（工具 JSON schema 依赖组件名/顺序/注解）。 */
public record PackageItem(
        @JsonSerialize(using = ToStringSerializer.class) Long id,
        String name,
        Long priceAmount,
        Integer durationMinutes,
        List<String> roomTypeIds) {

    public AiPackageItem toAttachmentItem() {
        return new AiPackageItem(id, name, priceAmount, durationMinutes, roomTypeIds);
    }
}
