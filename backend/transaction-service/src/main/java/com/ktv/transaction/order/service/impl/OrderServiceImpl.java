package com.ktv.transaction.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.ktv.common.auth.UserContext;
import com.ktv.common.constant.BookingConstant;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.mapper.OrderMapper;
import com.ktv.transaction.order.service.OrderService;
import com.ktv.transaction.order.vo.OrderVO;
import com.ktv.transaction.util.PageSupport;
import com.ktv.transaction.util.StoreScope;
import com.ktv.transaction.order.vo.PaymentResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

import static com.ktv.common.constant.PaymentConstant.*;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private final OrderTxService orderTxService;
    private final BookingMapper bookingMapper;
    private final BookingGateway bookingGateway;
    private final OrderMapper orderMapper;


    @Override
    @Transactional
    public OrderDO createPendingOrder(BookingDO booking) {
        // 与 bookingNo 同规则：先取雪花 ID，再取后 6 位拼业务编号
        long id = IdWorker.getId();
        String orderNo = ORDER_NO_PREFIX + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
                + String.format("%06d", id % ORDER_NO_SUFFIX_MOD);

        OrderDO order = new OrderDO();
        order.setId(id);
        order.setOrderNo(orderNo);
        order.setBookingId(booking.getId());
        order.setCustomerId(booking.getCustomerId());
        order.setTotalAmount(booking.getPackagePrice());
        order.setPayableAmount(booking.getPackagePrice());
        order.setPaidAmount(0L);
        order.setPaymentStatus(PAYMENT_PENDING);
        order.setPaymentChannel(PAYMENT_CHANNEL_PLATFORM_MOCK);
        order.setExpiresAt(booking.getExpiresAt());

        if (orderMapper.insert(order) <= 0) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "创建订单失败");
        }
        return order;
    }

    @Override
    public PaymentResultVO payOrder(Long customerId, Long orderId) {
        // 1、查询订单是否存在
        OrderDO orderDO = orderMapper.selectById(orderId);
        if (orderDO == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        // 2、校验订单是否属于当前用户
        if (!Objects.equals(orderDO.getCustomerId(), customerId)) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        // 3、已支付直接返回当前状态（openapi：支付成功或已支付均 200）
        if (PAYMENT_PAID.equals(orderDO.getPaymentStatus())) {
            return PaymentResultVO.from(orderDO, BookingConstant.BOOKING_CONFIRMED);
        }
        // 4、支付订单
        PaymentResultVO result = orderTxService.pay(orderDO);
        // 5、事务提交成功后刷新 V3 座位表：预约已 CONFIRMED，占位 expiresAt 清零，避免 Lua 当成过期 pending 跳过
        BookingDO booking = bookingMapper.selectById(orderDO.getBookingId());
        if (booking != null) {
            bookingGateway.onBookingPaid(booking.getRoomId(), booking.getId());
        }
        return result;
    }

    @Override
    public void cancelOrderByBookingId(Long bookingId) {
        // 1、更新订单状态
        LambdaUpdateWrapper<OrderDO> update = Wrappers.lambdaUpdate();
        update.eq(OrderDO::getBookingId, bookingId)
                .in(OrderDO::getPaymentStatus, PAYMENT_PENDING, PAYMENT_PAID)
                .eq(OrderDO::getDeleted, 0)
                .set(OrderDO::getPaymentStatus, PAYMENT_CLOSED);
        boolean updated = orderMapper.update(null, update) > 0;
        if (!updated) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
    }

    @Override
    public OrderDO getByBookingId(Long bookingId) {
        if (bookingId == null) {
            return null;
        }
        // 只读查询：orders.uk_booking_id 唯一，逻辑删自动生效；不改支付/取消逻辑
        return orderMapper.selectOne(Wrappers.<OrderDO>lambdaQuery().eq(OrderDO::getBookingId, bookingId));
    }

    @Override
    public PageResult<OrderVO> pageMyOrders(Long customerId, Integer page, Integer size, String paymentStatus) {
        PageSupport.checkLoggedIn(customerId);
        int normalizedPage = PageSupport.checkPage(page);
        int normalizedSize = PageSupport.checkPageSize(size);
        // 支付状态筛选值必须是契约枚举，拼错不能静默返回空列表
        checkPaymentStatus(paymentStatus);
        long total = orderMapper.countOrderPage(customerId, null, paymentStatus);
        List<OrderVO> records = orderMapper.selectOrderPage(
                customerId, null, paymentStatus, PageSupport.rowsToSkip(normalizedPage, normalizedSize), normalizedSize);
        return new PageResult<>(records, total, normalizedPage, normalizedSize);
    }

    @Override
    public OrderVO getMyOrder(Long customerId, Long orderId) {
        PageSupport.checkLoggedIn(customerId);
        OrderDO order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (!Objects.equals(order.getCustomerId(), customerId)) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        OrderVO detail = orderMapper.selectOrderDetail(orderId);
        if (detail == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        return detail;
    }

    @Override
    public PageResult<OrderVO> pageManageOrders(UserContext.LoginUser caller, Integer page, Integer size,
                                                Long storeId, String paymentStatus) {
        Long scopedStoreId = StoreScope.allowedStoreId(caller, storeId);
        int normalizedPage = PageSupport.checkPage(page);
        int normalizedSize = PageSupport.checkPageSize(size);
        // 支付状态筛选值必须是契约枚举，拼错不能静默返回空列表
        checkPaymentStatus(paymentStatus);
        long total = orderMapper.countOrderPage(null, scopedStoreId, paymentStatus);
        List<OrderVO> records = orderMapper.selectOrderPage(
                null, scopedStoreId, paymentStatus, PageSupport.rowsToSkip(normalizedPage, normalizedSize), normalizedSize);
        return new PageResult<>(records, total, normalizedPage, normalizedSize);
    }

    /** 校验支付状态筛选值：为空表示不筛选，不是契约枚举之一抛 40001。 */
    private static void checkPaymentStatus(String paymentStatus) {
        if (paymentStatus != null && !PAYMENT_STATUS_WHITELIST.contains(paymentStatus)) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
    }
}
