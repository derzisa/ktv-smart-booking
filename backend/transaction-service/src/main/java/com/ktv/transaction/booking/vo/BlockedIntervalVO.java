package com.ktv.transaction.booking.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 可用性阻塞区间（openapi v2.1.1 BlockedIntervalVO）。
 * 后端返回真实分钟区间；前端渲染时间轴时再按 [floor30(start), floor30(end)) 近似涂绿。
 */
@Getter
@Setter
public class BlockedIntervalVO {

    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String reason; // OCCUPIED / CLOSED
}