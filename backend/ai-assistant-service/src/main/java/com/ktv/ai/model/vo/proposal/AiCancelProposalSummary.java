package com.ktv.ai.model.vo.proposal;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;

/** 取消 proposal 摘要（openapi v4.4.0 AiCancelProposalSummary）；bookingId 按 openapi 输出字符串。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiCancelProposalSummary {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long bookingId;

    private String bookingNo;
    private String storeName;
    private String roomName;
    private LocalDateTime startTime;
    private String bookingStatus;
}
