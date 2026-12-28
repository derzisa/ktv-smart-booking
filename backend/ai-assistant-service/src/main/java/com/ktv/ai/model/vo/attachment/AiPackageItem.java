package com.ktv.ai.model.vo.attachment;

import com.ktv.ai.util.LongAmountSerializer;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.util.List;

/** 附件 PACKAGES 的套餐项（openapi v4.4.0 AiPackageItem）：priceAmount 为整数分（不被全局 Long→String 转成字符串）。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiPackageItem {

    private Long id;
    private String name;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long priceAmount;

    private Integer durationMinutes;
    private List<String> roomTypeIds;
}
