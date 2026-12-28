package com.ktv.ai.model.vo.attachment;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * AI 只读工具结构化附件（openapi v4.4.0 AiAttachment 4 种 type）。
 *
 * <p>只读展示用途、不可提交写操作；写操作确认卡走 proposal。
 * 一次回复最多 2 张卡：可选 1 张 STORES 门店卡 + 1 张主结果卡（ROOMS / PACKAGES / BOOKINGS），
 * 收敛规则由 {@code AttachmentCollector} 统一执行。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public abstract class AiAttachment {

    /** 附件类型：STORES / ROOMS / PACKAGES / BOOKINGS */
    private String type;
}
