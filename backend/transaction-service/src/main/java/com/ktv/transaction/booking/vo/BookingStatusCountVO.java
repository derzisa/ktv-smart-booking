package com.ktv.transaction.booking.vo;

import lombok.Getter;
import lombok.Setter;

/** 当前登录顾客的预约状态计数（openapi v2.1.2）。 */
@Getter
@Setter
public class BookingStatusCountVO {

    private long pendingPayment;
    private long confirmed;
    private long inUse;
    private long completed;
    private long cancelled;
    private long expired;
}
