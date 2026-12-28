package com.ktv.transaction.order.service;

import com.ktv.common.auth.UserContext;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.vo.OrderVO;
import com.ktv.transaction.order.vo.PaymentResultVO;

public interface OrderService {

    /**
     * 为待支付预约创建一条 PENDING_PAYMENT 订单。
     * 金额、截止时间与客户/预约关联全部取自 booking。
     */
    OrderDO createPendingOrder(BookingDO booking);

    /**
     * 支付订单。
     * 支付成功后，订单状态将变为 PAID。
     */
    PaymentResultVO payOrder(Long customerId, Long orderId);


    void cancelOrderByBookingId(Long bookingId);

    /**
     * 按预约 ID 只读查询关联订单（V4 creation-status 组装 BookingCreatedVO 用）。
     * 逻辑删除自动生效；不存在返回 null。
     */
    OrderDO getByBookingId(Long bookingId);

    /**
     * 我的订单分页。
     *
     * @param customerId    当前顾客ID
     * @param page          页码，从 1 开始
     * @param size          每页条数，最大 100
     * @param paymentStatus 支付状态筛选，可空
     * @return 当前顾客的订单
     */
    PageResult<OrderVO> pageMyOrders(Long customerId, Integer page, Integer size, String paymentStatus);

    /**
     * 我的订单详情。
     *
     * @param customerId 当前顾客ID
     * @param orderId    订单ID
     * @return 订单详情
     */
    OrderVO getMyOrder(Long customerId, Long orderId);

    /**
     * 管理端订单分页。
     *
     * @param caller        当前员工身份
     * @param page          页码，从 1 开始
     * @param size          每页条数，最大 100
     * @param storeId       门店筛选；门店账号强制本店
     * @param paymentStatus 支付状态筛选，可空
     * @return 权限范围内的订单
     */
    PageResult<OrderVO> pageManageOrders(UserContext.LoginUser caller, Integer page, Integer size,
                                         Long storeId, String paymentStatus);
}