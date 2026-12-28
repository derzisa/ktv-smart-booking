package com.ktv.ai.model.vo.attachment;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 附件 ROOMS 的包厢项（openapi v4.4.0 AiRoomItem）。
 * available/reason 仅 mode=AVAILABILITY 返回；LIST 模式二者为 null。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiRoomItem {

    private Long roomId;
    private String roomName;
    private Long roomTypeId;
    private String roomTypeName;
    private Integer minCapacity;
    private Integer maxCapacity;
    private String status;
    private Boolean available;
    private String reason;
}
