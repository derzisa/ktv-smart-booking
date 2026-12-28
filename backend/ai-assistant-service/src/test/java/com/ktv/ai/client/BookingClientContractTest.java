package com.ktv.ai.client;

import com.ktv.ai.config.FeignConfig;
import com.ktv.ai.config.FeignErrorDecoder;
import com.ktv.ai.config.FeignJsonDecoder;
import feign.Request;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** BookingClient 契约与 FeignConfig 超时/解码器断言。 */
@DisplayName("BookingClient 契约 / FeignConfig")
class BookingClientContractTest {

    @Test
    @DisplayName("BookingClient：@FeignClient(name=transaction-service, contextId=bookingClient, configuration=FeignConfig)")
    void feignClientAnnotationMatchesContract() {
        FeignClient annotation = BookingClient.class.getAnnotation(FeignClient.class);
        assertNotNull(annotation);
        assertEquals("transaction-service", annotation.name());
        assertEquals("bookingClient", annotation.contextId());
        assertEquals(FeignConfig.class, annotation.configuration()[0]);
    }

    @Test
    @DisplayName("6 个内部接口路径与方法正确（/internal/ai/**）")
    void methodMappingsMatchInternalContract() throws Exception {
        assertPost("precheck", "/internal/ai/bookings/precheck");
        assertPost("create", "/internal/ai/bookings");
        assertPost("cancel", "/internal/ai/bookings/{bookingId}/cancel");
        assertGet("getMyBooking", "/internal/ai/bookings/{bookingId}");
        assertGet("listMyBookings", "/internal/ai/bookings");
        assertGet("listRoomRealtime", "/internal/ai/room-realtime");
    }

    @Test
    @DisplayName("FeignConfig：连接 2s / 读取 5s，ErrorDecoder 为 FeignErrorDecoder")
    void feignConfigTimeoutsAndErrorDecoder() {
        FeignConfig config = new FeignConfig();
        Request.Options options = config.feignRequestOptions();
        assertNotNull(options);
        assertEquals(2000, options.connectTimeoutMillis());
        assertEquals(5000, options.readTimeoutMillis());
        assertInstanceOf(FeignErrorDecoder.class, config.feignErrorDecoder());
        assertInstanceOf(FeignJsonDecoder.class,
                config.feignDecoder(tools.jackson.databind.json.JsonMapper.builder().build()));
    }

    @Test
    @DisplayName("requireListRoomRealtime：date 以 ISO yyyy-MM-dd 传给下游（Feign 直接编码 LocalDate 会变 2026/12/28）")
    void roomRealtimeDateFormattedAsIso() {
        java.util.List<String> captured = new java.util.ArrayList<>();
        BookingClient stub = new BookingClient() {
            @Override
            public com.ktv.common.result.Result<com.ktv.ai.model.vo.client.BookingPrecheckVO> precheck(
                    com.ktv.ai.model.dto.client.InternalAiBookingCreateRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public com.ktv.common.result.Result<com.ktv.ai.model.vo.client.BookingCreateResult> create(
                    com.ktv.ai.model.dto.client.InternalAiBookingCreateRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public com.ktv.common.result.Result<Void> cancel(Long bookingId,
                    com.ktv.ai.model.dto.client.InternalAiCustomerRequest request) {
                throw new UnsupportedOperationException();
            }

            @Override
            public com.ktv.common.result.Result<com.ktv.ai.model.vo.client.BookingVO> getMyBooking(Long bookingId, Long customerId) {
                throw new UnsupportedOperationException();
            }

            @Override
            public com.ktv.common.result.Result<com.ktv.common.result.PageResult<com.ktv.ai.model.vo.client.BookingVO>> listMyBookings(
                    Long customerId, String status, Integer limit) {
                throw new UnsupportedOperationException();
            }

            @Override
            public com.ktv.common.result.Result<java.util.List<com.ktv.ai.model.vo.client.RoomRealtimeVO>> listRoomRealtime(
                    Long storeId, String date) {
                captured.add(storeId + "|" + date);
                return com.ktv.common.result.Result.ok(java.util.List.of());
            }
        };
        stub.requireListRoomRealtime(1007L, java.time.LocalDate.of(2026, 12, 28));
        assertEquals(java.util.List.of("1007|2026-12-28"), captured);
    }

    private static void assertPost(String methodName, String path) throws Exception {
        Method method = findMethod(methodName);
        PostMapping mapping = method.getAnnotation(PostMapping.class);
        assertNotNull(mapping, methodName + " 应为 @PostMapping");
        assertTrue(java.util.Arrays.asList(mapping.value()).contains(path), methodName + " path 不符");
    }

    private static void assertGet(String methodName, String path) throws Exception {
        Method method = findMethod(methodName);
        GetMapping mapping = method.getAnnotation(GetMapping.class);
        assertNotNull(mapping, methodName + " 应为 @GetMapping");
        assertTrue(java.util.Arrays.asList(mapping.value()).contains(path), methodName + " path 不符");
    }

    private static Method findMethod(String name) throws Exception {
        return java.util.Arrays.stream(BookingClient.class.getDeclaredMethods())
                .filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
    }
}
