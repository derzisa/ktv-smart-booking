package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.proposal.AiBookProposal;

import java.time.LocalDateTime;

/**
 * prepareBooking 返回给模型的结果：绝不含 confirmToken；仅提示已生成待确认方案，未写库/未占座/未下单。
 * 失败时 prepared=false + error（结构化错误，复用 ResultCode）。
 */
public record PrepareBookingResult(
        boolean prepared,
        String type,
        String storeName,
        String roomName,
        String roomTypeName,
        String setMealName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Integer durationMinutes,
        Long payableAmount,
        String notice,
        AiToolError error) {

    public static final String NOTICE = "已生成待确认预约方案，需用户在页面确认卡片点击确认后才下单；确认前未写库、未占座。";

    public static PrepareBookingResult ok(String storeName, String roomName, String roomTypeName,
                                          String setMealName, LocalDateTime startTime, LocalDateTime endTime,
                                          Integer durationMinutes, Long payableAmount) {
        return new PrepareBookingResult(true, AiBookProposal.TYPE_BOOK, storeName, roomName, roomTypeName,
                setMealName, startTime, endTime, durationMinutes, payableAmount, NOTICE, null);
    }

    public static PrepareBookingResult failed(AiToolError error) {
        return new PrepareBookingResult(false, AiBookProposal.TYPE_BOOK, null, null, null, null,
                null, null, null, null, null, error);
    }
}
