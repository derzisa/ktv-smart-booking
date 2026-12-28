package com.ktv.transaction.booking.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * V4 异步创建处理状态（openapi v4.0.0 BookingCreationStatusVO）：
 * status=PENDING/SUCCESS/FAILED；booking 仅 SUCCESS；code/message 仅 FAILED。
 * 用静态工厂保证字段为空时不乱填（其余字段保持 null，按项目现有 Jackson 默认输出）。
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingCreationStatusVO {

    private String status;
    private BookingCreatedVO booking;
    private Integer code;
    private String message;

    public static BookingCreationStatusVO pending() {
        return new BookingCreationStatusVO("PENDING", null, null, null);
    }

    public static BookingCreationStatusVO success(BookingCreatedVO booking) {
        return new BookingCreationStatusVO("SUCCESS", booking, null, null);
    }

    public static BookingCreationStatusVO failed(Integer code, String message) {
        return new BookingCreationStatusVO("FAILED", null, code, message);
    }
}
