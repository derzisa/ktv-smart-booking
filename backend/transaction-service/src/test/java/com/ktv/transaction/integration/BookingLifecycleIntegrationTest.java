package com.ktv.transaction.integration;

import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 集成链路：创建 → 支付 → 取消，走 Controller + 真实 MySQL，断言数据库终态而不只看 HTTP 200。
 */
@DisplayName("集成：预约创建/支付/取消全链路")
class BookingLifecycleIntegrationTest extends AbstractTransactionDbTest {

    @Test
    @DisplayName("创建→支付→取消：booking/orders 终态与查询/统计一致")
    void createPayCancelLifecycle() throws Exception {
        LocalDateTime start = tomorrowAt(19);
        MvcResult created = createBookingViaApi(CUSTOMER_A, start);

        assertEquals(200, created.getResponse().getStatus());
        long bookingId = bookingIdOf(created);
        long orderId = orderIdOf(created);
        assertEquals("PENDING_PAYMENT", bookingStatus(bookingId));
        assertEquals("PENDING_PAYMENT", paymentStatus(orderId));
        assertEquals(PACKAGE_PRICE, count("SELECT payable_amount FROM orders WHERE id = ?", orderId));

        // 我的预约分页 / 详情 / 状态统计（顾客范围）
        mockMvc.perform(get("/api/bookings").headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].bookingStatus").value("PENDING_PAYMENT"));
        mockMvc.perform(get("/api/bookings/{id}", bookingId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookingStatus").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.data.paymentStatus").value("PENDING_PAYMENT"));
        mockMvc.perform(get("/api/bookings/status-counts").headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingPayment").value(1))
                .andExpect(jsonPath("$.data.confirmed").value(0));

        // 模拟支付：订单 PAID、预约 CONFIRMED、截止时间清空
        mockMvc.perform(post("/api/orders/{id}/pay", orderId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.data.bookingStatus").value("CONFIRMED"));
        assertEquals("CONFIRMED", bookingStatus(bookingId));
        assertEquals("PAID", paymentStatus(orderId));
        assertNull(jdbc.queryForObject("SELECT expires_at FROM booking WHERE id = ?", LocalDateTime.class, bookingId));
        assertNotNull(jdbc.queryForObject("SELECT paid_at FROM orders WHERE id = ?", LocalDateTime.class, orderId));

        mockMvc.perform(get("/api/orders/{id}", orderId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));
        mockMvc.perform(get("/api/bookings/status-counts").headers(asCustomer(CUSTOMER_A)))
                .andExpect(jsonPath("$.data.pendingPayment").value(0))
                .andExpect(jsonPath("$.data.confirmed").value(1));

        // 取消：预约 CANCELLED、订单 CLOSED
        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertEquals("CANCELLED", bookingStatus(bookingId));
        assertEquals("CLOSED", paymentStatus(orderId));
        mockMvc.perform(get("/api/bookings/status-counts").headers(asCustomer(CUSTOMER_A)))
                .andExpect(jsonPath("$.data.cancelled").value(1))
                .andExpect(jsonPath("$.data.confirmed").value(0));
    }

    @Test
    @DisplayName("重复取消：第二次返回 40902，终态不变")
    void cancelTwiceReturns409() throws Exception {
        MvcResult created = createBookingViaApi(CUSTOMER_A, tomorrowAt(20));
        long bookingId = bookingIdOf(created);

        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        assertEquals("CANCELLED", bookingStatus(bookingId));
    }

    @Test
    @DisplayName("取消后支付：返回 40902，订单保持 CLOSED")
    void payAfterCancelReturns409() throws Exception {
        MvcResult created = createBookingViaApi(CUSTOMER_A, tomorrowAt(21));
        long bookingId = bookingIdOf(created);
        long orderId = orderIdOf(created);

        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/orders/{id}/pay", orderId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        assertEquals("CLOSED", paymentStatus(orderId));
        assertEquals("CANCELLED", bookingStatus(bookingId));
    }

    @Test
    @DisplayName("时间冲突：同一包厢同一区间第二次创建返回 40901")
    void duplicateIntervalReturnsConflict() throws Exception {
        LocalDateTime start = tomorrowAt(22);
        MvcResult first = createBookingViaApi(CUSTOMER_A, start);
        assertEquals(200, first.getResponse().getStatus());

        MvcResult second = createBookingViaApi(CUSTOMER_A, start);
        assertEquals(409, second.getResponse().getStatus());
        assertEquals(40901, ((Number) com.jayway.jsonpath.JsonPath.read(responseBody(second), "$.code")).intValue());

        assertEquals(1, count("SELECT COUNT(*) FROM booking WHERE room_id = ? AND deleted = 0", TEST_ROOM_ID));
    }

    @Test
    @DisplayName("顾客分页只返回本人预约")
    void myBookingsOnlyContainOwnData() throws Exception {
        createBookingViaApi(CUSTOMER_A, tomorrowAt(18));
        createBookingViaApi(CUSTOMER_B, tomorrowAt(21));

        mockMvc.perform(get("/api/bookings").headers(asCustomer(CUSTOMER_A))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/bookings").headers(asCustomer(CUSTOMER_B)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }
}
