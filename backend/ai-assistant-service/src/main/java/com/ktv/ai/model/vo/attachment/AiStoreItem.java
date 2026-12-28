package com.ktv.ai.model.vo.attachment;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalTime;

/** 附件 STORES 的门店项（openapi v4.4.0 AiStoreItem）：id 全局 Long→字符串，时间 HH:mm:ss。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiStoreItem {

    private Long id;
    private String name;
    private String city;
    private String district;
    private String address;
    private String contactNumber;
    private LocalTime openTime;
    private LocalTime closeTime;
    private String status;
}
