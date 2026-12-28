package com.ktv.transaction.config;

import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.persist.ReservationStatusStore;
import com.ktv.transaction.booking.service.impl.BookingServiceImpl;
import com.ktv.transaction.client.RoomReadClient;
import com.ktv.transaction.client.RoomTypeReadClient;
import com.ktv.transaction.client.SetMealReadClient;
import com.ktv.transaction.client.StoreReadClient;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.order.service.OrderService;
import com.ktv.transaction.util.FeignResponses;
import feign.Request;
import feign.Response;
import feign.codec.ErrorDecoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Feign 非 2xx 语义收口：
 * 下游 404 → 40401；其余非 2xx → 50001；2xx 仍走 FeignResponses。
 */
class FeignErrorDecoderTest {

    private final ErrorDecoder decoder = new FeignErrorDecoder();

    @Test
    @DisplayName("下游 404 → BizException(NOT_FOUND/40401)，不再被兜成 50001")
    void notFoundMapsTo40401() {
        Exception ex = decoder.decode("StoreReadClient#getById(Long)", response(404));

        BizException biz = assertInstanceOf(BizException.class, ex);
        assertEquals(ResultCode.NOT_FOUND, biz.getResultCode());
        assertEquals(40401, biz.getResultCode().getCode());
    }

    @Test
    @DisplayName("下游 500 → BizException(SYSTEM_ERROR/50001)")
    void serverErrorMapsTo50001() {
        BizException biz = assertInstanceOf(BizException.class,
                decoder.decode("StoreReadClient#getById(Long)", response(500)));
        assertEquals(ResultCode.SYSTEM_ERROR, biz.getResultCode());
        assertEquals(50001, biz.getResultCode().getCode());
    }

    @Test
    @DisplayName("其他非 2xx（400/503）统一 50001，且 decoder 永不返回 null")
    void otherNon2xxMapsTo50001() {
        for (int status : new int[]{400, 401, 403, 409, 503}) {
            Exception ex = decoder.decode("RoomReadClient#getById(Long)", response(status));
            BizException biz = assertInstanceOf(BizException.class, ex);
            assertEquals(ResultCode.SYSTEM_ERROR, biz.getResultCode(), "status=" + status);
        }
    }

    @Test
    @DisplayName("200 业务码路径仍由 FeignResponses 守门")
    void successBusinessCodeStillHandledByFeignResponses() {
        assertEquals("ok", FeignResponses.requireData(Result.ok("ok"), "资源"));

        BizException notFound = assertThrows(BizException.class,
                () -> FeignResponses.requireData(Result.fail(ResultCode.NOT_FOUND), "资源"));
        assertEquals(ResultCode.NOT_FOUND, notFound.getResultCode());

        BizException systemError = assertThrows(BizException.class,
                () -> FeignResponses.requireData(Result.fail(ResultCode.SYSTEM_ERROR), "资源"));
        assertEquals(ResultCode.SYSTEM_ERROR, systemError.getResultCode());
    }

    @Test
    @DisplayName("FeignConfig 注册的 decoder 就是 FeignErrorDecoder")
    void feignConfigRegistersDecoder() {
        assertInstanceOf(FeignErrorDecoder.class, new FeignConfig().feignErrorDecoder());
    }

    @Test
    @DisplayName("创建预约：room 不存在 → 40401（不再 500/50001）")
    void createBookingPropagatesNotFoundFromRoomLookup() {
        SetMealReadClient setMeal = mock(SetMealReadClient.class);
        RoomReadClient room = mock(RoomReadClient.class);
        when(setMeal.requireById(anyLong())).thenReturn(
                new SetMealReadDTO(3001L, "2小时套餐", 5900L, 120, "ON_SALE", List.of(4001L)));
        when(room.requireById(anyLong())).thenThrow(new BizException(ResultCode.NOT_FOUND));

        BizException ex = assertThrows(BizException.class,
                () -> buildService(setMeal, room).createBooking(9_000_001L, futureDto()));

        assertEquals(ResultCode.NOT_FOUND, ex.getResultCode());
    }

    @Test
    @DisplayName("创建预约：门店不存在 → 40401")
    void createBookingPropagatesNotFoundFromStoreLookup() {
        SetMealReadClient setMeal = mock(SetMealReadClient.class);
        RoomReadClient room = mock(RoomReadClient.class);
        StoreReadClient store = mock(StoreReadClient.class);
        when(setMeal.requireById(anyLong())).thenReturn(
                new SetMealReadDTO(3001L, "2小时套餐", 5900L, 120, "ON_SALE", List.of(4001L)));
        when(room.requireById(anyLong())).thenReturn(
                new RoomReadDTO(2001L, 1001L, 4001L, "V01", "ENABLED", "小包", 6, 2, 8));
        when(store.requireById(anyLong())).thenThrow(new BizException(ResultCode.NOT_FOUND));

        BizException ex = assertThrows(BizException.class,
                () -> buildService(setMeal, room, store).createBooking(9_000_001L, futureDto()));

        assertEquals(ResultCode.NOT_FOUND, ex.getResultCode());
    }

    private BookingServiceImpl buildService(SetMealReadClient setMeal, RoomReadClient room) {
        return buildService(setMeal, room, mock(StoreReadClient.class));
    }

    private BookingServiceImpl buildService(SetMealReadClient setMeal, RoomReadClient room, StoreReadClient store) {
        BookingMapper bookingMapper = mock(BookingMapper.class);
        return new BookingServiceImpl(bookingMapper, mock(BookingGateway.class), setMeal, room, store,
                mock(RoomTypeReadClient.class), mock(OrderService.class), mock(ReservationStatusStore.class));
    }

    private BookingCreateDTO futureDto() {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId("2001");
        dto.setSetMealId("3001");
        dto.setStartTime(LocalDateTime.now().plusDays(1).withHour(20).withMinute(0)
                .withSecond(0).withNano(0));
        return dto;
    }

    private Response response(int status) {
        return Response.builder()
                .status(status)
                .reason("test")
                .request(Request.create(Request.HttpMethod.GET,
                        "http://store-service/api/test", Map.of(), null, StandardCharsets.UTF_8))
                .headers(Map.of())
                .build();
    }
}
