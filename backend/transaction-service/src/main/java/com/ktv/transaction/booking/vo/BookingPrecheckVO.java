package com.ktv.transaction.booking.vo;

import com.ktv.transaction.util.LongAmountSerializer;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;

import java.time.LocalDateTime;

/**
 * 预约只读预检/报价结果（供 AI 助手 prepareBooking 预检与报价使用）。
 *
 * <p>由 {@code BookingService.precheckBooking} 在复用 createBooking 全部业务校验与冲突判定后组装；
 * 不写库、不占座、不发 MQ。payableAmount 为整数分（系统无折扣，等于套餐价）。
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingPrecheckVO {

    private Long storeId;
    private String storeName;
    private Long roomId;
    private String roomName;
    private Long roomTypeId;
    private String roomTypeName;
    private Long setMealId;
    private String setMealName;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer durationMinutes;

    @JsonSerialize(using = LongAmountSerializer.class)
    private Long payableAmount;
}
