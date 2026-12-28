package com.ktv.ai.client;

import com.ktv.ai.config.FeignConfig;
import com.ktv.ai.model.dto.client.InternalAiBookingCreateRequest;
import com.ktv.ai.model.dto.client.InternalAiCustomerRequest;
import com.ktv.ai.model.vo.client.BookingCreateResult;
import com.ktv.ai.model.vo.client.BookingPrecheckVO;
import com.ktv.ai.model.vo.client.BookingVO;
import com.ktv.ai.model.vo.client.RoomRealtimeVO;
import com.ktv.ai.util.FeignResponses;
import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * transaction-service 内部预约接口（/internal/ai/**）：
 * 仅供 ai-assistant-service 经 Feign 调用；不进网关、不进 openapi、无 JWT，依赖服务只绑回环/容器内网。
 */
@FeignClient(name = "transaction-service", contextId = "bookingClient", configuration = FeignConfig.class)
public interface BookingClient {

    @PostMapping("/internal/ai/bookings/precheck")
    Result<BookingPrecheckVO> precheck(@RequestBody InternalAiBookingCreateRequest request);

    @PostMapping("/internal/ai/bookings")
    Result<BookingCreateResult> create(@RequestBody InternalAiBookingCreateRequest request);

    @PostMapping("/internal/ai/bookings/{bookingId}/cancel")
    Result<Void> cancel(@PathVariable("bookingId") Long bookingId,
                        @RequestBody InternalAiCustomerRequest request);

    @GetMapping("/internal/ai/bookings/{bookingId}")
    Result<BookingVO> getMyBooking(@PathVariable("bookingId") Long bookingId,
                                   @RequestParam("customerId") Long customerId);

    @GetMapping("/internal/ai/bookings")
    Result<PageResult<BookingVO>> listMyBookings(@RequestParam("customerId") Long customerId,
                                                 @RequestParam(value = "status", required = false) String status,
                                                 @RequestParam("limit") Integer limit);

    @GetMapping("/internal/ai/room-realtime")
    Result<List<RoomRealtimeVO>> listRoomRealtime(@RequestParam("storeId") Long storeId,
                                                  @RequestParam("date") String date);

    default BookingPrecheckVO requirePrecheck(InternalAiBookingCreateRequest request) {
        return FeignResponses.requireData(precheck(request), "预约预检");
    }

    default BookingCreateResult requireCreate(InternalAiBookingCreateRequest request) {
        return FeignResponses.requireData(create(request), "创建预约");
    }

    default void requireCancel(Long bookingId, InternalAiCustomerRequest request) {
        FeignResponses.requireSuccess(cancel(bookingId, request), "取消预约");
    }

    default BookingVO requireGetMyBooking(Long bookingId, Long customerId) {
        return FeignResponses.requireData(getMyBooking(bookingId, customerId), "预约详情");
    }

    default PageResult<BookingVO> requireListMyBookings(Long customerId, String status, Integer limit) {
        return FeignResponses.requireData(listMyBookings(customerId, status, limit), "预约列表");
    }

    default List<RoomRealtimeVO> requireListRoomRealtime(Long storeId, LocalDate date) {
        // date 必须显式格式化为 ISO yyyy-MM-dd：Feign 直接编码 LocalDate 会得到 2026/12/28（区域短格式），下游 40001
        return FeignResponses.requireData(
                listRoomRealtime(storeId, date.format(DateTimeFormatter.ISO_LOCAL_DATE)), "房态列表");
    }
}
