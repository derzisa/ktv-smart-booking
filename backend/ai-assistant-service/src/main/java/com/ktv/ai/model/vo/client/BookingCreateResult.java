package com.ktv.ai.model.vo.client;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 创建预约的内部结果：Controller 按 reservationId 是否为空区分 202 / 200。
 * - sync：booking 非空、reservationId 为空 → HTTP 200 + BookingCreatedVO；
 * - async 受理：reservationId 非空、booking 为空 → HTTP 202 + BookingCreationAcceptedVO。
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class BookingCreateResult {

    private BookingCreatedVO booking;
    private String reservationId;

    public static BookingCreateResult sync(BookingCreatedVO booking) {
        return new BookingCreateResult(booking, null);
    }

    public static BookingCreateResult accepted(String reservationId) {
        return new BookingCreateResult(null, reservationId);
    }
}
