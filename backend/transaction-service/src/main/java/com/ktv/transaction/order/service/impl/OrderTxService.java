package com.ktv.transaction.order.service.impl;

import com.ktv.common.constant.BookingConstant;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.mapper.OrderMapper;
import com.ktv.transaction.order.vo.PaymentResultVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OrderTxService {
    private final OrderMapper orderMapper;
    private final BookingMapper bookingMapper;

    @Transactional
    public PaymentResultVO pay(OrderDO orderDO) {
        // 0、拿到订单id
        Long orderId = orderDO.getId();
        // 1、确认预约，修改预约状态
        int i1 = bookingMapper.confirmPending(orderDO.getBookingId());
        if (i1 != 1) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
        // 2、标记订单已支付
        int i2 = orderMapper.markPaid(orderId);
        if (i2 != 1) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
        OrderDO updated = orderMapper.selectById(orderId);
        return PaymentResultVO.from(updated, BookingConstant.BOOKING_CONFIRMED);
    }
}
