package com.ktv.transaction.booking.vo;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 可用性当前状态（openapi v2.0 CurrentStatusVO）。 */
@Getter
@Setter
public class CurrentStatusVO {

    private String status; // FREE / BOOKED / IN_USE
    private LocalDateTime endsAt;
}