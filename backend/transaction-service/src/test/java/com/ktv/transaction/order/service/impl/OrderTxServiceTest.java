package com.ktv.transaction.order.service.impl;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.mapper.OrderMapper;
import com.ktv.transaction.order.vo.PaymentResultVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderTxServiceTest {

    private OrderMapper orderMapper;
    private BookingMapper bookingMapper;
    private OrderTxService orderTxService;

    @BeforeEach
    void setUp() {
        orderMapper = mock(OrderMapper.class);
        bookingMapper = mock(BookingMapper.class);
        orderTxService = new OrderTxService(orderMapper, bookingMapper);
    }

    private static OrderDO order() {
        OrderDO order = new OrderDO();
        order.setId(9L);
        order.setOrderNo("OR20261126000001");
        order.setBookingId(9001L);
        order.setCustomerId(7001L);
        order.setPayableAmount(5900L);
        order.setPaidAmount(5900L);
        order.setPaymentStatus("PAID");
        return order;
    }

    @Test
    void confirmPendingZeroShortCircuitsBeforeMarkPaid() {
        when(bookingMapper.confirmPending(anyLong())).thenReturn(0);

        BizException ex = assertThrows(BizException.class, () -> orderTxService.pay(order()));

        assertEquals(ResultCode.STATUS_NOT_ALLOWED, ex.getResultCode());
        verify(orderMapper, never()).markPaid(anyLong());
    }

    @Test
    void markPaidZeroThrows40902() {
        when(bookingMapper.confirmPending(anyLong())).thenReturn(1);
        when(orderMapper.markPaid(anyLong())).thenReturn(0);

        BizException ex = assertThrows(BizException.class, () -> orderTxService.pay(order()));

        assertEquals(ResultCode.STATUS_NOT_ALLOWED, ex.getResultCode());
    }

    @Test
    void successfulPaymentUsesReadBackPaymentStatus() {
        when(bookingMapper.confirmPending(anyLong())).thenReturn(1);
        when(orderMapper.markPaid(anyLong())).thenReturn(1);
        when(orderMapper.selectById(any())).thenReturn(order());

        PaymentResultVO result = orderTxService.pay(order());

        assertEquals("PAID", result.getPaymentStatus());
        assertEquals("CONFIRMED", result.getBookingStatus());
        assertEquals(5900L, result.getPaidAmount());
    }
}