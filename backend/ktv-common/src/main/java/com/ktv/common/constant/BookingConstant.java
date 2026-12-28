package com.ktv.common.constant;

import java.util.Set;

/**
 * 预约域的字典型与数值型常量。
 * <p>约定：状态、原因这类"业务词汇"放这里，禁止在业务代码里散落魔法值。
 */
public interface BookingConstant {
    /** 预约状态：待支付（创建后的初始状态，15 分钟未支付由调度关闭） */
    String BOOKING_PENDING_PAYMENT = "PENDING_PAYMENT";
    /** 预约状态：已确认（支付成功，等待到点开门） */
    String BOOKING_CONFIRMED = "CONFIRMED";
    /** 预约状态：使用中（已到 start_time，模拟开门事件已写） */
    String BOOKING_IN_USE = "IN_USE";
    /** 预约状态：已完成（到 end_time 正常结束） */
    String BOOKING_COMPLETED = "COMPLETED";
    /** 预约状态：已取消（顾客取消或管理端取消） */
    String BOOKING_CANCELLED = "CANCELLED";
    /** 预约状态：已过期（待支付超时，区间释放） */
    String BOOKING_EXPIRED = "EXPIRED";

    /** 预约状态白名单：以契约 enum 为准 */
    Set<String> BOOKING_STATUS_WHITELIST = Set.of(
            BOOKING_PENDING_PAYMENT,
            BOOKING_CONFIRMED,
            BOOKING_IN_USE,
            BOOKING_COMPLETED,
            BOOKING_CANCELLED,
            BOOKING_EXPIRED);

    /** 查询套餐时长的业务上限：8 小时，超过按参数错误拒绝 */
    int MAX_QUERY_DURATION_MINUTES = 480;

    /** 最晚可查/可订的天数：今天起共 5 天，即今天 ~ today+4 */
    int MAX_BOOKING_DAYS_AHEAD = 4;

    /** 清洁缓冲：占用结束后额外保留的分钟数，防止前后两单无缝衔接 */
    int CLEANING_MINUTES = 3;

    /** 半小时的分钟数：时间轴起点对齐到半点用（10:37 → 10:30） */
    int HALF_HOUR_MINUTES = 30;

    /** 全店房态一次拉取包厢的页大小：一页拉完不翻页（普通门店远到不了 1000 间） */
    int TIMELINE_ROOM_PAGE_SIZE = 1000;

    /** 待支付订单的支付时限（分钟）：超时由调度任务关闭订单、释放区间 */
    int PAY_EXPIRE_MINUTES = 15;

    /** 房间状态：启用（停用 / 维修中的房间不参与可用性计算） */
    String ROOM_ENABLED = "ENABLED";

    /** 房态：空闲（无任何有效占用） */
    String ROOM_STATUS_FREE = "FREE";
    /** 房态：已订（有 CONFIRMED 预约覆盖当前时刻） */
    String ROOM_STATUS_BOOKED = "BOOKED";
    /** 房态：使用中（有 IN_USE 预约覆盖当前时刻） */
    String ROOM_STATUS_IN_USE = "IN_USE";

    /** 封禁原因：已被预约占用 */
    String REASON_OCCUPIED = "OCCUPIED";
    /** 封禁原因：不在营业时段内 */
    String REASON_CLOSED = "CLOSED";

    /** 套餐状态：在售（OFF_SALE 的套餐不能下单） */
    String SET_MEAL_ON_SALE = "ON_SALE";

    /** 门店状态：营业中（CLOSED 的门店不接受预约） */
    String STORE_STATUS_OPEN = "OPEN";
}
