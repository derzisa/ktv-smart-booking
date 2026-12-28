package com.ktv.transaction.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** ai-assistant-service 内部接口 /internal/ai/bookings** 请求体：customerId + 预约创建参数。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class InternalAiBookingCreateRequest {

    private Long customerId;
    private String roomId;
    private String setMealId;
    private LocalDateTime startTime;
}
