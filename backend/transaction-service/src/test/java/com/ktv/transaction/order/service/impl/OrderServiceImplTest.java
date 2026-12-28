package com.ktv.transaction.order.service.impl;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.mapper.OrderMapper;
import com.ktv.transaction.order.vo.OrderVO;
import com.ktv.transaction.order.vo.PaymentResultVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OrderServiceImplTest {

    private OrderMapper orderMapper;
    private OrderTxService orderTxService;
    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        orderMapper = mock(OrderMapper.class);
        orderTxService = mock(OrderTxService.class);
        orderService = new OrderServiceImpl(orderTxService, mock(BookingMapper.class),
                mock(BookingGateway.class), orderMapper);
    }

    @Test
    void pageMyOrdersUsesCustomerScopeAndPagination() {
        OrderVO order = new OrderVO();
        order.setOrderId(1L);
        when(orderMapper.countOrderPage(7001L, null, "PAID")).thenReturn(12L);
        when(orderMapper.selectOrderPage(7001L, null, "PAID", 10L, 10)).thenReturn(List.of(order));

        PageResult<OrderVO> result = orderService.pageMyOrders(7001L, 2, 10, "PAID");

        assertEquals(12L, result.getTotal());
        assertEquals(2, result.getPage());
        assertEquals(10, result.getSize());
        assertEquals(1, result.getRecords().size());
    }

    @Test
    void pageMyOrdersRejectsInvalidPaging() {
        BizException pageEx = assertThrows(BizException.class,
                () -> orderService.pageMyOrders(7001L, 0, 10, null));
        BizException sizeEx = assertThrows(BizException.class,
                () -> orderService.pageMyOrders(7001L, 1, 101, null));

        assertEquals(ResultCode.PARAM_ERROR, pageEx.getResultCode());
        assertEquals(ResultCode.PARAM_ERROR, sizeEx.getResultCode());
        verifyNoInteractions(orderMapper);
    }

    @Test
    void getMyOrderChecksExistenceAndOwnership() {
        when(orderMapper.selectById(9L)).thenReturn(null);
        OrderDO other = order(10L, 7002L, "PAID");
        when(orderMapper.selectById(10L)).thenReturn(other);
        OrderDO own = order(11L, 7001L, "PAID");
        when(orderMapper.selectById(11L)).thenReturn(own);
        OrderVO detail = new OrderVO();
        detail.setOrderId(11L);
        when(orderMapper.selectOrderDetail(11L)).thenReturn(detail);

        BizException missing = assertThrows(BizException.class,
                () -> orderService.getMyOrder(7001L, 9L));
        BizException denied = assertThrows(BizException.class,
                () -> orderService.getMyOrder(7001L, 10L));
        OrderVO result = orderService.getMyOrder(7001L, 11L);

        assertEquals(ResultCode.NOT_FOUND, missing.getResultCode());
        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());
        assertEquals(11L, result.getOrderId());
    }

    @Test
    void manageOrderStoreScope() {
        UserContext.LoginUser storeStaff = new UserContext.LoginUser(1L, "STAFF", 2, 1001L);
        when(orderMapper.countOrderPage(null, 1001L, null)).thenReturn(0L);
        when(orderMapper.selectOrderPage(null, 1001L, null, 0L, 10)).thenReturn(List.of());

        PageResult<OrderVO> result = orderService.pageManageOrders(storeStaff, 1, 10, null, null);

        assertEquals(0L, result.getTotal());
        BizException denied = assertThrows(BizException.class,
                () -> orderService.pageManageOrders(storeStaff, 1, 10, 2002L, null));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());
    }

    @Test
    void manageOrderHeadquarterAndCustomerScope() {
        UserContext.LoginUser headquarter = new UserContext.LoginUser(2L, "STAFF", 1, null);
        UserContext.LoginUser customer = new UserContext.LoginUser(3L, "CUSTOMER", null, null);
        when(orderMapper.countOrderPage(null, 1001L, "PAID")).thenReturn(1L);
        when(orderMapper.selectOrderPage(null, 1001L, "PAID", 0L, 10))
                .thenReturn(List.of(new OrderVO()));

        PageResult<OrderVO> result = orderService.pageManageOrders(
                headquarter, 1, 10, 1001L, "PAID");

        assertEquals(1L, result.getTotal());
        BizException denied = assertThrows(BizException.class,
                () -> orderService.pageManageOrders(customer, 1, 10, null, null));
        assertEquals(ResultCode.FORBIDDEN, denied.getResultCode());
    }

    @Test
    void pageMyOrdersRejectsUnknownPaymentStatus() {
        BizException ex = assertThrows(BizException.class,
                () -> orderService.pageMyOrders(7001L, 1, 10, "BOGUS"));

        assertEquals(ResultCode.PARAM_ERROR, ex.getResultCode());
        verifyNoInteractions(orderMapper);
    }

    @Test
    void pageManageOrdersRejectsUnknownPaymentStatus() {
        UserContext.LoginUser headquarter = new UserContext.LoginUser(2L, "STAFF", 1, null);

        BizException ex = assertThrows(BizException.class,
                () -> orderService.pageManageOrders(headquarter, 1, 10, null, "BOGUS"));

        assertEquals(ResultCode.PARAM_ERROR, ex.getResultCode());
        verifyNoInteractions(orderMapper);
    }

    private static BookingDO booking() {
        BookingDO booking = new BookingDO();
        booking.setId(9001L);
        booking.setCustomerId(7001L);
        booking.setPackagePrice(12800L);
        booking.setExpiresAt(LocalDateTime.of(2026, 11, 26, 19, 15));
        return booking;
    }

    private static OrderDO order(long id, long customerId, String paymentStatus) {
        OrderDO order = new OrderDO();
        order.setId(id);
        order.setOrderNo("OR20261126000001");
        order.setBookingId(9001L);
        order.setCustomerId(customerId);
        order.setPayableAmount(5900L);
        order.setPaymentStatus(paymentStatus);
        order.setPaidAmount(0L);
        return order;
    }

    @Test
    void createsPendingOrderFromBooking() {
        when(orderMapper.insert(any(OrderDO.class))).thenReturn(1);

        OrderDO order = orderService.createPendingOrder(booking());

        ArgumentCaptor<OrderDO> captor = ArgumentCaptor.forClass(OrderDO.class);
        verify(orderMapper).insert(captor.capture());
        OrderDO saved = captor.getValue();

        assertNotNull(order.getId());
        assertTrue(Pattern.matches("OR\\d{8}\\d{6}", order.getOrderNo()), order.getOrderNo());
        String expectedSuffix = String.format("%06d", order.getId() % 1_000_000L);
        assertEquals("OR" + LocalDateTime.now().format(DateTimeFormatter.BASIC_ISO_DATE) + expectedSuffix,
                order.getOrderNo());
        assertEquals(9001L, saved.getBookingId());
        assertEquals(7001L, saved.getCustomerId());
        assertEquals(12800L, saved.getTotalAmount());
        assertEquals(12800L, saved.getPayableAmount());
        assertEquals(0L, saved.getPaidAmount());
        assertEquals("PENDING_PAYMENT", saved.getPaymentStatus());
        assertEquals("PLATFORM_MOCK", saved.getPaymentChannel());
        assertEquals(LocalDateTime.of(2026, 11, 26, 19, 15), saved.getExpiresAt());
        assertEquals(order.getId(), saved.getId());
        assertEquals(order.getOrderNo(), saved.getOrderNo());
    }

    @Test
    void insertFailureThrowsSystemError() {
        when(orderMapper.insert(any(OrderDO.class))).thenReturn(0);

        BizException ex = assertThrows(BizException.class, () -> orderService.createPendingOrder(booking()));

        assertEquals(ResultCode.SYSTEM_ERROR, ex.getResultCode());
        assertEquals("创建订单失败", ex.getMessage());
    }

    @Test
    void transactionUsesDefaultPropagation() throws Exception {
        Method method = OrderServiceImpl.class.getMethod("createPendingOrder", BookingDO.class);
        Transactional transactional = method.getAnnotation(Transactional.class);

        assertNotNull(transactional);
        assertEquals(Propagation.REQUIRED, transactional.propagation());
    }

    @Test
    void payMissingOrderReturns40401() {
        when(orderMapper.selectById(any())).thenReturn(null);

        BizException ex = assertThrows(BizException.class, () -> orderService.payOrder(7001L, 9L));

        assertEquals(ResultCode.NOT_FOUND, ex.getResultCode());
        verifyNoInteractions(orderTxService);
    }

    @Test
    void payOtherCustomersOrderReturns40302() {
        when(orderMapper.selectById(any())).thenReturn(order(9L, 7002L, "PENDING_PAYMENT"));

        BizException ex = assertThrows(BizException.class, () -> orderService.payOrder(7001L, 9L));

        assertEquals(ResultCode.DATA_SCOPE_DENIED, ex.getResultCode());
        verifyNoInteractions(orderTxService);
    }

    @Test
    void alreadyPaidReturns200WithoutCallingTx() {
        when(orderMapper.selectById(any())).thenReturn(order(9L, 7001L, "PAID"));

        PaymentResultVO result = orderService.payOrder(7001L, 9L);

        assertEquals("PAID", result.getPaymentStatus());
        assertEquals("CONFIRMED", result.getBookingStatus());
        verifyNoInteractions(orderTxService);
    }

    @Test
    void pendingOrderCallsTx() {
        OrderDO pending = order(9L, 7001L, "PENDING_PAYMENT");
        when(orderMapper.selectById(any())).thenReturn(pending);
        PaymentResultVO txResult = PaymentResultVO.from(pending, "CONFIRMED");
        when(orderTxService.pay(pending)).thenReturn(txResult);

        PaymentResultVO result = orderService.payOrder(7001L, 9L);

        assertSame(txResult, result);
        verify(orderTxService).pay(pending);
    }
}