package com.ktv.transaction.booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** openapi v2.0 BookingCreateDTO；startTime 由 common Jackson 按 +08:00 解析为本地时间。 */
@Getter
@Setter
public class BookingCreateDTO {

    @NotBlank(message = "包厢ID不能为空")
    private String roomId;

    @NotBlank(message = "套餐ID不能为空")
    private String setMealId;

    @NotNull(message = "开始时间不能为空")
    private LocalDateTime startTime;
}