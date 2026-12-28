package com.ktv.transaction.booking.controller;

import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.dto.InternalAiBookingCreateRequest;
import com.ktv.transaction.booking.dto.InternalAiCustomerRequest;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.service.RoomRealtimeService;
import com.ktv.transaction.booking.vo.BookingPrecheckVO;
import com.ktv.transaction.booking.vo.BookingVO;
import com.ktv.transaction.booking.vo.RoomRealtimeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * AI 助手内部预约接口：仅供 ai-assistant-service 经 Feign 调用。
 *
 * <p>路径在 {@code /internal/ai/**} 下：网关不路由、ktv-common 用户拦截器（仅 /api/**）不介入、无 JWT，
 * 依赖服务默认只绑 127.0.0.1 / 容器内网访问；只做参数转交，不写业务判断，全部委托 {@link BookingService} / {@link RoomRealtimeService}；
 * 业务异常沿用 BizException → GlobalExceptionHandler 输出 Result{code,message} 与原 HTTP 状态。
 */
@RestController
@RequestMapping("/internal/ai")
@RequiredArgsConstructor
public class InternalAiBookingController {

    private final BookingService bookingService;
    private final RoomRealtimeService roomRealtimeService;

    /** 只读预检/报价：委托 precheckBooking。 */
    @PostMapping("/bookings/precheck")
    public Result<BookingPrecheckVO> precheck(@RequestBody InternalAiBookingCreateRequest request) {
        return Result.ok(bookingService.precheckBooking(request.getCustomerId(), toCreateDto(request)));
    }

    /** 创建预约：委托 createBooking，恒 200 返回 BookingCreateResult（200/202 分流由 ai 服务 confirm 做）。 */
    @PostMapping("/bookings")
    public Result<BookingCreateResult> create(@RequestBody InternalAiBookingCreateRequest request) {
        return Result.ok(bookingService.createBooking(request.getCustomerId(), toCreateDto(request)));
    }

    /** 取消预约：委托 cancelBooking，成功 data=null。 */
    @PostMapping("/bookings/{bookingId}/cancel")
    public Result<Void> cancel(@PathVariable("bookingId") Long bookingId,
                               @RequestBody InternalAiCustomerRequest request) {
        bookingService.cancelBooking(request.getCustomerId(), bookingId);
        return Result.ok();
    }

    /** 本人预约单条详情：委托 getMyBooking。 */
    @GetMapping("/bookings/{bookingId}")
    public Result<BookingVO> getMyBooking(@PathVariable("bookingId") Long bookingId,
                                          @RequestParam("customerId") Long customerId) {
        return Result.ok(bookingService.getMyBooking(customerId, bookingId));
    }

    /** 本人预约分页：委托 pageMyBookings（固定第 1 页，limit 默认 5）。 */
    @GetMapping("/bookings")
    public Result<PageResult<BookingVO>> listMyBookings(
            @RequestParam("customerId") Long customerId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "limit", defaultValue = "5") Integer limit) {
        return Result.ok(bookingService.pageMyBookings(customerId, 1, limit, status));
    }

    /** 门店全店实时房态：委托 listRoomRealtime（date 为 yyyy-MM-dd）。 */
    @GetMapping("/room-realtime")
    public Result<List<RoomRealtimeVO>> listRoomRealtime(
            @RequestParam("storeId") Long storeId,
            @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(roomRealtimeService.listRoomRealtime(storeId, date));
    }

    private static BookingCreateDTO toCreateDto(InternalAiBookingCreateRequest request) {
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setRoomId(request.getRoomId());
        dto.setSetMealId(request.getSetMealId());
        dto.setStartTime(request.getStartTime());
        return dto;
    }
}
