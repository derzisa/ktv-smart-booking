package com.ktv.common.constant;

import java.util.Set;

public interface PaymentConstant {
    String PAYMENT_PENDING = "PENDING_PAYMENT";
    String PAYMENT_PAID = "PAID";
    String PAYMENT_CLOSED = "CLOSED";
    String PAYMENT_REFUNDED = "REFUNDED";

    /** 支付状态白名单：以契约 enum 为准 */
    Set<String> PAYMENT_STATUS_WHITELIST = Set.of(
            PAYMENT_PENDING, PAYMENT_PAID, PAYMENT_CLOSED, PAYMENT_REFUNDED);

    String ORDER_NO_PREFIX = "OR";
    String PAYMENT_CHANNEL_PLATFORM_MOCK = "PLATFORM_MOCK";
    Long ORDER_NO_SUFFIX_MOD = 1_000_000L;
}
