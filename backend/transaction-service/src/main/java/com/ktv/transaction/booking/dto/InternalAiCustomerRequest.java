package com.ktv.transaction.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** ai-assistant-service 内部接口 /internal/ai/bookings/{id}/cancel 请求体：只携带 customerId。 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class InternalAiCustomerRequest {

    private Long customerId;
}
