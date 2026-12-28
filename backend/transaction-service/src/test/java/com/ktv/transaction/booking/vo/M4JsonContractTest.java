package com.ktv.transaction.booking.vo;

import com.ktv.common.config.JacksonConfig;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.device.vo.DeviceEventVO;
import com.ktv.transaction.order.vo.OrderVO;
import com.ktv.transaction.order.vo.PaymentResultVO;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** openapi v2.1 序列化契约：ID 是字符串、金额是数字、时间带 +08:00。 */
class M4JsonContractTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(new JacksonConfig().ktvJacksonModule())
            .build();

    @Test
    void bookingCreatedKeepsIdStringAndAmountNumber() {
        BookingCreatedVO vo = new BookingCreatedVO();
        vo.setBookingId(1L);
        vo.setOrderId(2L);
        vo.setPayableAmount(7900L);
        vo.setStartTime(LocalDateTime.of(2026, 11, 25, 18, 0));

        String json = mapper.writeValueAsString(vo);

        assertTrue(json.contains("\"bookingId\":\"1\""), json);
        assertTrue(json.contains("\"orderId\":\"2\""), json);
        assertTrue(json.contains("\"payableAmount\":7900"), json);
        assertTrue(json.contains("\"startTime\":\"2026-11-25T18:00:00+08:00\""), json);
    }

    @Test
    void bookingAndOrderAmountsStayNumeric() {
        BookingVO booking = new BookingVO();
        booking.setBookingId(1L);
        booking.setOrderId(2L);
        booking.setCustomerId(3L);
        booking.setPackagePrice(7900L);
        String bookingJson = mapper.writeValueAsString(booking);
        assertTrue(bookingJson.contains("\"bookingId\":\"1\""), bookingJson);
        assertTrue(bookingJson.contains("\"orderId\":\"2\""), bookingJson);
        assertTrue(bookingJson.contains("\"customerId\":\"3\""), bookingJson);
        assertTrue(bookingJson.contains("\"packagePrice\":7900"), bookingJson);

        OrderVO order = new OrderVO();
        order.setOrderId(3L);
        order.setTotalAmount(7900L);
        order.setPayableAmount(7900L);
        order.setPaidAmount(7900L);
        String orderJson = mapper.writeValueAsString(order);
        assertTrue(orderJson.contains("\"totalAmount\":7900"), orderJson);
        assertTrue(orderJson.contains("\"payableAmount\":7900"), orderJson);
        assertTrue(orderJson.contains("\"paidAmount\":7900"), orderJson);

        PaymentResultVO payment = new PaymentResultVO();
        payment.setOrderId(3L);
        payment.setPaidAmount(7900L);
        String paymentJson = mapper.writeValueAsString(payment);
        assertTrue(paymentJson.contains("\"paidAmount\":7900"), paymentJson);
    }

    @Test
    void deviceEventIncludesBookingAndRoomSnapshots() {
        DeviceEventVO vo = new DeviceEventVO();
        vo.setId(1L);
        vo.setBookingId(2L);
        vo.setBookingNo("BK20261125000001");
        vo.setRoomId(3L);
        vo.setRoomName("V01");

        String json = mapper.writeValueAsString(vo);

        assertTrue(json.contains("\"bookingNo\":\"BK20261125000001\""), json);
        assertTrue(json.contains("\"roomName\":\"V01\""), json);
    }

    @Test
    void bookingCreateParsesOffsetDateTime() {
        BookingCreateDTO dto = mapper.readValue("""
                {"roomId":"1","setMealId":"2","startTime":"2026-11-25T18:07:00+08:00"}
                """, BookingCreateDTO.class);

        assertEquals("1", dto.getRoomId());
        assertEquals("2", dto.getSetMealId());
        assertEquals(LocalDateTime.of(2026, 11, 25, 18, 7), dto.getStartTime());
    }
}