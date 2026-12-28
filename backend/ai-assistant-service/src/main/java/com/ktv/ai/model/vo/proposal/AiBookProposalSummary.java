package com.ktv.ai.model.vo.proposal;

import com.ktv.ai.util.LongAmountSerializer;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;

/** 预约 proposal 摘要（openapi v4.4.0 AiBookProposalSummary）；payableAmount 必须输出整数分。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AiBookProposalSummary {

    private String storeName;
    private String roomName;
    private String roomTypeName;
    private String setMealName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer durationMinutes;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long payableAmount;
}
