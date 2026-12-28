package com.ktv.transaction.booking.controller;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreationAcceptedVO;
import com.ktv.transaction.booking.vo.BookingCreationStatusVO;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.booking.vo.BookingStatusCountVO;
import com.ktv.transaction.booking.vo.BookingVO;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * 预约生命周期接口：创建/取消、管理端与个人查询（支付在 OrderController，房态查询在 RoomRealtimeController）。
 * <p>方法顺序：核心写路径 → 核心读路径 → 普通查询/统计；新增接口沿用该顺序。
 */
@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {
    private final BookingService bookingService;

    /**
     * 创建预约并生成待支付订单（200 / 202 双响应）。
     * <p>sync 返回 200 + BookingCreatedVO；async + MQ 受理返回 202 + reservationId，用 creation-status 轮询结果。
     */
    @PostMapping
    public ResponseEntity<Result<?>> createBooking(@Validated @RequestBody BookingCreateDTO dto) {
        UserContext.LoginUser loginUser = requireLogin();
        BookingCreateResult result = bookingService.createBooking(loginUser.id(), dto);
        if (result.reservationId() != null) {
            // async 受理：202 + reservationId（status=PENDING）
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(Result.ok(BookingCreationAcceptedVO.pending(result.reservationId())));
        }
        // sync / async 回退：200 + BookingCreatedVO
        return ResponseEntity.ok(Result.ok(result.booking()));
    }

    /**
     * 查询异步创建预约的处理状态：登录 + 归属校验（非本人 40302）。
     * <p>查询本身成功即 200，业务处理结果在 data.status（PENDING/SUCCESS/FAILED）。
     */
    @GetMapping("/{reservationId}/creation-status")
    public Result<BookingCreationStatusVO> getCreationStatus(@PathVariable("reservationId") String reservationId) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(bookingService.getCreationStatus(loginUser.id(), reservationId));
    }

    /** 取消待支付或已确认的预约并同步关闭订单；只有 PENDING_PAYMENT / CONFIRMED 可取消，其余状态返回 40902。 */
    @PostMapping("/{id}/cancel")
    public Result<?> cancelBooking(@PathVariable("id") Long id) {
        UserContext.LoginUser loginUser = requireLogin();
        bookingService.cancelBooking(loginUser.id(), id);
        return Result.ok();
    }

    /** 管理端预约分页：总部可查全部门店，门店账号强制收敛到本店；忽略或伪造 storeId 不会越权。 */
    @GetMapping("/manage")
    public Result<PageResult<BookingVO>> pageManageBookings(
            @RequestParam(value = "page", defaultValue = "1") Integer page,
            @RequestParam(value = "size", defaultValue = "10") Integer size,
            @RequestParam(value = "storeId", required = false) Long storeId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(bookingService.pageManageBookings(loginUser, page, size, storeId, status, date));
    }

    /** 我的预约分页（顾客本人）；customerId 来自登录身份，不接受前端传入。 */
    @GetMapping
    public Result<PageResult<BookingVO>> pageMyBookings(
            @RequestParam(value = "page", defaultValue = "1") Integer page,
            @RequestParam(value = "size", defaultValue = "10") Integer size,
            @RequestParam(value = "status", required = false) String status) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(bookingService.pageMyBookings(loginUser.id(), page, size, status));
    }

    /** 我的预约详情：非本人预约返回 40302，不存在返回 40401。 */
    @GetMapping("/{id}")
    public Result<BookingVO> getMyBooking(@PathVariable("id") Long id) {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(bookingService.getMyBooking(loginUser.id(), id));
    }

    /** 我的预约按状态统计。 */
    @GetMapping("/status-counts")
    public Result<BookingStatusCountVO> getStatusCounts() {
        UserContext.LoginUser loginUser = requireLogin();
        return Result.ok(bookingService.getStatusCounts(loginUser.id()));
    }

    private static UserContext.LoginUser requireLogin() {
        // 身份由网关验签后通过 X-Account-Id 注入；直连时的空身份做防御性 401
        UserContext.LoginUser loginUser = UserContext.get();
        if (loginUser == null || loginUser.id() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return loginUser;
    }
}
