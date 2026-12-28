package com.ktv.ai.config;

import com.ktv.ai.model.vo.client.BookingVO;
import com.ktv.common.config.JacksonConfig;
import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import feign.Request;
import feign.RequestTemplate;
import feign.Response;
import feign.codec.DecodeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * FeignJsonDecoder 单测：使用 ktv-common JacksonConfig 的 JsonMapper 解码下游 Result 体，
 * 带 +08:00 偏移的 LocalDateTime 与字符串化 Long 必须可解码。
 */
@DisplayName("FeignJsonDecoder")
class FeignJsonDecoderTest {

    private final JsonMapper jsonMapper = JsonMapper.builder()
            .addModule(new JacksonConfig().ktvJacksonModule())
            .build();
    private final FeignJsonDecoder decoder = new FeignJsonDecoder(jsonMapper);

    /** 借用该方法签名拿到 Result<PageResult<BookingVO>> 的泛型 Type。 */
    @SuppressWarnings("unused")
    private static Result<PageResult<BookingVO>> bookingPageSignature() {
        return null;
    }

    private static Response response(int status, String body) {
        Request request = Request.create(Request.HttpMethod.GET, "/internal/ai/bookings",
                Map.of(), Request.Body.empty(), new RequestTemplate());
        Response.Builder builder = Response.builder().status(status).reason("ok").request(request);
        if (body != null) {
            builder.body(body, StandardCharsets.UTF_8);
        }
        return builder.build();
    }

    @Test
    @DisplayName("解码 BookingVO 分页：+08:00 偏移时间与字符串 Long 正常反序列化")
    void decodesOffsetDateTimeAndStringLong() throws Exception {
        String body = "{\"code\":0,\"message\":\"OK\",\"data\":{\"records\":[{"
                + "\"bookingId\":\"1234567890123456789\",\"bookingNo\":\"BK20261224848769\","
                + "\"orderId\":\"1234567890123456790\",\"orderNo\":\"OR20261224957633\","
                + "\"paymentStatus\":\"PENDING_PAYMENT\",\"customerId\":\"990000000000000001\","
                + "\"storeId\":\"1001\",\"storeName\":\"测试店\","
                + "\"roomId\":\"1001001\",\"roomName\":\"V101\",\"roomTypeName\":\"小包\","
                + "\"setMealId\":\"900000000000000010\",\"setMealName\":\"2小时套餐\",\"packagePrice\":5900,"
                + "\"durationMinutes\":120,\"startTime\":\"2026-12-28T14:00:00+08:00\","
                + "\"endTime\":\"2026-12-28T16:00:00+08:00\",\"bookingStatus\":\"PENDING_PAYMENT\","
                + "\"expiresAt\":\"2026-12-27T15:00:36+08:00\",\"createdAt\":\"2026-12-24T02:45:36+08:00\""
                + "}],\"total\":1,\"page\":1,\"size\":5}}";
        Type type = FeignJsonDecoderTest.class
                .getDeclaredMethod("bookingPageSignature").getGenericReturnType();
        @SuppressWarnings("unchecked")
        Result<PageResult<BookingVO>> result = (Result<PageResult<BookingVO>>) decoder.decode(response(200, body), type);
        assertNotNull(result);
        assertEquals(0, result.getCode());
        BookingVO vo = result.getData().getRecords().get(0);
        assertEquals(1234567890123456789L, vo.getBookingId());
        assertEquals(LocalDateTime.of(2026, 12, 24, 2, 45, 36), vo.getCreatedAt());
        assertEquals(LocalDateTime.of(2026, 12, 28, 14, 0, 0), vo.getStartTime());
    }

    @Test
    @DisplayName("解码 Result<Void>（data=null）与空响应体")
    void decodesVoidResultAndEmptyBody() throws Exception {
        Method m = FeignJsonDecoderTest.class.getDeclaredMethod("voidSignature");
        Object decoded = decoder.decode(response(200, "{\"code\":0,\"message\":\"OK\",\"data\":null}"),
                m.getGenericReturnType());
        @SuppressWarnings("unchecked")
        Result<Void> result = (Result<Void>) decoded;
        assertEquals(0, result.getCode());
        assertNull(result.getData());

        assertNull(decoder.decode(response(200, null), m.getGenericReturnType()));
        assertNull(decoder.decode(response(200, ""), m.getGenericReturnType()));
    }

    @Test
    @DisplayName("非法 JSON：抛 DecodeException（不吞）")
    void invalidJsonThrowsDecodeException() throws Exception {
        Method m = FeignJsonDecoderTest.class.getDeclaredMethod("voidSignature");
        assertThrows(DecodeException.class, () -> decoder.decode(response(200, "not-json"), m.getGenericReturnType()));
    }

    @SuppressWarnings("unused")
    private static Result<Void> voidSignature() {
        return null;
    }
}
