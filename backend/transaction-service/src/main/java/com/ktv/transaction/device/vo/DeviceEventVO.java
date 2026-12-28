package com.ktv.transaction.device.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 开门事件查询响应（openapi v2.1 DeviceEventVO）。 */
@Getter
@Setter
public class DeviceEventVO {

    private Long id;
    private Long bookingId;
    private String bookingNo;
    private Long roomId;
    private String roomName;
    private String eventType;
    private String eventStatus;
    private LocalDateTime occurredAt;
}