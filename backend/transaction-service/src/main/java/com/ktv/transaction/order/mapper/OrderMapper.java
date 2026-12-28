package com.ktv.transaction.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.vo.OrderVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OrderMapper extends BaseMapper<OrderDO> {

    /**
     * 支付订单
     */
    int markPaid(Long orderId);

    /**
     * 关闭待支付订单（按 bookingId，一会一单）
     */
    int closePendingOrderByBookingId(@Param("bookingId") Long bookingId);

    long countOrderPage(@Param("customerId") Long customerId,
                        @Param("storeId") Long storeId,
                        @Param("paymentStatus") String paymentStatus);

    List<OrderVO> selectOrderPage(@Param("customerId") Long customerId,
                                  @Param("storeId") Long storeId,
                                  @Param("paymentStatus") String paymentStatus,
                                  @Param("offset") long offset,
                                  @Param("limit") int limit);

    OrderVO selectOrderDetail(@Param("orderId") Long orderId);
}