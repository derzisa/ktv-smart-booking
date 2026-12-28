package com.ktv.transaction.security;

import com.jayway.jsonpath.JsonPath;
import com.ktv.transaction.integration.support.AbstractTransactionDbTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 越权与数据范围：身份头由网关写入，这里用 MockMvc 模拟身份头，验证下游服务自己的范围判断。
 * 覆盖：匿名 401、跨顾客 40302、跨门店 40301/40302、总部全量、门店伪造 storeId 参数。
 */
@DisplayName("越权：匿名/跨顾客/跨门店/总部范围")
class TransactionSecurityTest extends AbstractTransactionDbTest {

    @Test
    @DisplayName("无身份头访问私有接口：40101")
    void anonymousRequestsReturn401() throws Exception {
        mockMvc.perform(get("/api/bookings"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/bookings/status-counts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/device-events"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(post("/api/bookings/1/cancel"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(get("/api/bookings/1/creation-status"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
        mockMvc.perform(post("/api/orders/1/pay"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("顾客 A 读取顾客 B 的预约：40302 且不返回 B 的数据")
    void customerCannotReadOthersBooking() throws Exception {
        MvcResult created = createBookingViaApi(CUSTOMER_B, tomorrowAt(19));
        long bookingId = bookingIdOf(created);

        mockMvc.perform(get("/api/bookings/{id}", bookingId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302))
                .andExpect(jsonPath("$.data").doesNotExist());

        mockMvc.perform(get("/api/bookings/{id}", bookingId).headers(asCustomer(CUSTOMER_B)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookingId").value(String.valueOf(bookingId)));
    }

    @Test
    @DisplayName("creation-status：本人可查 SUCCESS，他人 40302；非数字 40001")
    void creationStatusScopeAndParamValidation() throws Exception {
        MvcResult created = createBookingViaApi(CUSTOMER_B, tomorrowAt(19));
        long bookingId = bookingIdOf(created);

        mockMvc.perform(get("/api/bookings/{reservationId}/creation-status", bookingId)
                        .headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));

        mockMvc.perform(get("/api/bookings/{reservationId}/creation-status", bookingId)
                        .headers(asCustomer(CUSTOMER_B)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
                .andExpect(jsonPath("$.data.booking.bookingId").value(String.valueOf(bookingId)));

        mockMvc.perform(get("/api/bookings/{reservationId}/creation-status", "abc")
                        .headers(asCustomer(CUSTOMER_B)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("顾客 A 支付/取消顾客 B 的订单与预约：40302")
    void customerCannotPayOrCancelOthers() throws Exception {
        MvcResult created = createBookingViaApi(CUSTOMER_B, tomorrowAt(19));
        long bookingId = bookingIdOf(created);
        long orderId = orderIdOf(created);

        mockMvc.perform(post("/api/orders/{id}/pay", orderId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));

        assertEquals("PENDING_PAYMENT", paymentStatus(orderId));
        assertEquals("PENDING_PAYMENT", bookingStatus(bookingId));
    }

    @Test
    @DisplayName("顾客不能调用管理端接口：40301")
    void customerCannotReadManagePages() throws Exception {
        mockMvc.perform(get("/api/bookings/manage").headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
        mockMvc.perform(get("/api/orders/manage").headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    @DisplayName("门店账号：只能看本店预约，伪造 storeId 参数 40302")
    void storeStaffBookingScope() throws Exception {
        insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "CONFIRMED",
                tomorrowAt(18), tomorrowAt(18).plusMinutes(DURATION_MINUTES), null);
        insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrowAt(20), tomorrowAt(20).plusMinutes(DURATION_MINUTES), null);

        mockMvc.perform(get("/api/bookings/manage").headers(asStoreStaff(TEST_STORE_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].storeId").value(String.valueOf(TEST_STORE_ID)));

        mockMvc.perform(get("/api/bookings/manage").headers(asStoreStaff(TEST_STORE_ID))
                        .param("storeId", String.valueOf(OTHER_STORE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));

        mockMvc.perform(get("/api/bookings/manage").headers(asHeadquarter())
                        .param("storeId", String.valueOf(OTHER_STORE_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].storeId").value(String.valueOf(OTHER_STORE_ID)));

        mockMvc.perform(get("/api/bookings/manage").headers(asHeadquarter()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total", greaterThanOrEqualTo(2)));
    }

    @Test
    @DisplayName("门店账号：只能看本店订单，伪造 storeId 参数 40302；总部看全部")
    void storeStaffOrderScope() throws Exception {
        long bookingX = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "CONFIRMED",
                tomorrowAt(18), tomorrowAt(18).plusMinutes(DURATION_MINUTES), null);
        long bookingY = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "CONFIRMED",
                tomorrowAt(20), tomorrowAt(20).plusMinutes(DURATION_MINUTES), null);
        insertOrder(bookingX, CUSTOMER_A, "PAID");
        insertOrder(bookingY, CUSTOMER_B, "PAID");

        mockMvc.perform(get("/api/orders/manage").headers(asStoreStaff(TEST_STORE_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/orders/manage").headers(asStoreStaff(TEST_STORE_ID))
                        .param("storeId", String.valueOf(OTHER_STORE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));
        mockMvc.perform(get("/api/orders/manage").headers(asHeadquarter()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total", greaterThanOrEqualTo(2)));
    }

    @Test
    @DisplayName("开门记录：顾客只看本人，门店只看本店，总部看全部")
    void deviceEventScope() throws Exception {
        long bookingX = insertBooking(CUSTOMER_A, TEST_STORE_ID, TEST_ROOM_ID, "IN_USE",
                LocalDateTime.now().minusMinutes(30), LocalDateTime.now().plusMinutes(60), null);
        long bookingY = insertBooking(CUSTOMER_B, OTHER_STORE_ID, OTHER_ROOM_ID, "IN_USE",
                LocalDateTime.now().minusMinutes(30), LocalDateTime.now().plusMinutes(60), null);
        insertOpenDoorEvent(bookingX, TEST_ROOM_ID);
        insertOpenDoorEvent(bookingY, OTHER_ROOM_ID);

        MvcResult customerView = mockMvc.perform(get("/api/device-events").headers(asCustomer(CUSTOMER_A)))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, JsonPath.<java.util.List<?>>read(responseBody(customerView), "$.data").size());
        assertEquals(String.valueOf(bookingX),
                JsonPath.read(responseBody(customerView), "$.data[0].bookingId"));

        MvcResult storeView = mockMvc.perform(get("/api/device-events").headers(asStoreStaff(TEST_STORE_ID)))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(1, JsonPath.<java.util.List<?>>read(responseBody(storeView), "$.data").size());

        mockMvc.perform(get("/api/device-events").headers(asStoreStaff(TEST_STORE_ID))
                        .param("storeId", String.valueOf(OTHER_STORE_ID)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40302));

        MvcResult headquarterView = mockMvc.perform(get("/api/device-events").headers(asHeadquarter()))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(JsonPath.<java.util.List<?>>read(responseBody(headquarterView), "$.data").size() >= 2);
    }
}
