package com.ktv.transaction.booking.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * V4 异步落库受理结果（openapi v4.0.0 BookingCreationAcceptedVO）：HTTP 202 返回。
 * status 固定 PENDING，reservationId = booking.id 字符串，用于轮询 creation-status。
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingCreationAcceptedVO {

    private String reservationId;
    private String status;

    public static BookingCreationAcceptedVO pending(String reservationId) {
        return new BookingCreationAcceptedVO(reservationId, "PENDING");
    }
}
