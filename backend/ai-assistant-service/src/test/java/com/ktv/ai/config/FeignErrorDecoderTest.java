package com.ktv.ai.config;

import com.ktv.ai.util.FeignResponses;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import feign.Request;
import feign.RequestTemplate;
import feign.Response;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Feign 错误解码与返回值守门单测：
 * 非 2xx 响应体 Result{code,message} 保留下游业务码与原文案（40901/40401/40302 等）；体不可解析退 50001；
 * 2xx 但 code != 0 也按业务码抛出（防止业务错误被吞）。
 */
@DisplayName("FeignErrorDecoder / FeignResponses")
class FeignErrorDecoderTest {

    private final FeignErrorDecoder decoder = new FeignErrorDecoder();

    private static Response response(int status, String body) {
        Request request = Request.create(Request.HttpMethod.POST, "/internal/ai/bookings",
                Map.of(), Request.Body.empty(), new RequestTemplate());
        Response.Builder builder = Response.builder().status(status).reason("err").request(request);
        if (body != null) {
            builder.body(body, StandardCharsets.UTF_8);
        }
        return builder.build();
    }

    @Test
    @DisplayName("非 2xx + 可解析 Result 体：保留业务码与原文案（40901 / 40401 / 40302 / 40902）")
    void decodesBusinessCodeAndMessageFromBody() {
        Exception conflict = decoder.decode("BookingClient#create", response(409,
                "{\"code\":40901,\"message\":\"预约时间区间冲突\",\"data\":null}"));
        BizException conflictBiz = assertInstanceOf(BizException.class, conflict);
        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, conflictBiz.getResultCode());
        assertEquals("预约时间区间冲突", conflictBiz.getMessage());

        Exception notFound = decoder.decode("BookingClient#getMyBooking", response(404,
                "{\"code\":40401,\"message\":\"资源不存在\",\"data\":null}"));
        assertEquals(ResultCode.NOT_FOUND, assertInstanceOf(BizException.class, notFound).getResultCode());

        Exception denied = decoder.decode("BookingClient#cancel", response(403,
                "{\"code\":40302,\"message\":\"越权访问\",\"data\":null}"));
        BizException deniedBiz = assertInstanceOf(BizException.class, denied);
        assertEquals(ResultCode.DATA_SCOPE_DENIED, deniedBiz.getResultCode());
        assertEquals("越权访问", deniedBiz.getMessage());

        Exception status = decoder.decode("BookingClient#cancel", response(409,
                "{\"code\":40902,\"message\":\"自定义状态原因\",\"data\":null}"));
        BizException statusBiz = assertInstanceOf(BizException.class, status);
        assertEquals(ResultCode.STATUS_NOT_ALLOWED, statusBiz.getResultCode());
        assertEquals("自定义状态原因", statusBiz.getMessage(), "保留下游原文案");
    }

    @Test
    @DisplayName("响应体缺失/不可解析：50001 兜底（404 无体 → 40401）")
    void unparsableBodyFallsBackToSystemError() {
        Exception invalid = decoder.decode("BookingClient#create", response(500, "not-json"));
        BizException invalidBiz = assertInstanceOf(BizException.class, invalid);
        assertEquals(ResultCode.SYSTEM_ERROR, invalidBiz.getResultCode());

        Exception noCode = decoder.decode("BookingClient#create", response(409, "{\"message\":\"x\"}"));
        assertEquals(ResultCode.SYSTEM_ERROR, assertInstanceOf(BizException.class, noCode).getResultCode());

        Exception empty404 = decoder.decode("BookingClient#getMyBooking", response(404, null));
        assertEquals(ResultCode.NOT_FOUND, assertInstanceOf(BizException.class, empty404).getResultCode());

        Exception empty500 = decoder.decode("BookingClient#create", response(500, ""));
        assertEquals(ResultCode.SYSTEM_ERROR, assertInstanceOf(BizException.class, empty500).getResultCode());
    }

    @Test
    @DisplayName("FeignResponses：2xx 但 code != 0 也按业务码+原文案抛出；requireSuccess 允许 data=null；data 缺失 50001")
    void feignResponsesGuard2xxBusinessErrors() {
        Result<Object> conflict = new Result<>(40901, "预约时间区间冲突", null);
        BizException conflictEx = assertThrows(BizException.class,
                () -> FeignResponses.requireData(conflict, "预约预检"));
        assertEquals(ResultCode.BOOKING_TIME_CONFLICT, conflictEx.getResultCode());
        assertEquals("预约时间区间冲突", conflictEx.getMessage());

        Result<Object> denied = new Result<>(40302, "越权访问", null);
        BizException deniedEx = assertThrows(BizException.class,
                () -> FeignResponses.requireData(denied, "预约详情"));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, deniedEx.getResultCode());

        // data=null 但成功：requireSuccess 允许（取消接口 Result<Void>）
        FeignResponses.requireSuccess(Result.ok(), "取消预约");
        BizException cancelEx = assertThrows(BizException.class,
                () -> FeignResponses.requireSuccess(new Result<>(40902, "当前状态不允许该操作", null), "取消预约"));
        assertEquals(ResultCode.STATUS_NOT_ALLOWED, cancelEx.getResultCode());
        assertEquals("当前状态不允许该操作", cancelEx.getMessage());

        // 成功但 data 缺失：requireData 明确失败 50001
        BizException missingData = assertThrows(BizException.class,
                () -> FeignResponses.requireData(Result.ok(), "预约详情"));
        assertEquals(ResultCode.SYSTEM_ERROR, missingData.getResultCode());
        assertTrue(missingData.getMessage().contains("预约详情"));

        BizException nullResponse = assertThrows(BizException.class,
                () -> FeignResponses.requireData(null, "预约列表"));
        assertEquals(ResultCode.SYSTEM_ERROR, nullResponse.getResultCode());
    }
}
