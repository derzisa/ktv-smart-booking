package com.ktv.ai.model.record.tool;

import com.ktv.ai.model.vo.proposal.AiCancelProposal;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDateTime;

/**
 * prepareCancel 返回给模型的结果：绝不含 confirmToken；仅提示已生成待确认取消方案，确认前未取消。
 * 失败时 prepared=false + error（结构化错误，复用 ResultCode）。
 */
public record PrepareCancelResult(
        boolean prepared,
        String type,
        @JsonSerialize(using = ToStringSerializer.class) Long bookingId,
        String bookingNo,
        String storeName,
        String roomName,
        LocalDateTime startTime,
        String bookingStatus,
        String notice,
        AiToolError error) {

    public static final String NOTICE = "已生成待确认取消方案，需用户在页面确认卡片点击确认后才会取消；确认前预约仍有效。";

    public static PrepareCancelResult ok(Long bookingId, String bookingNo, String storeName, String roomName,
                                         LocalDateTime startTime, String bookingStatus) {
        return new PrepareCancelResult(true, AiCancelProposal.TYPE_CANCEL, bookingId, bookingNo,
                storeName, roomName, startTime, bookingStatus, NOTICE, null);
    }

    public static PrepareCancelResult failed(AiToolError error) {
        return new PrepareCancelResult(false, AiCancelProposal.TYPE_CANCEL, null, null, null, null,
                null, null, null, error);
    }
}
