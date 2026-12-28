package com.ktv.transaction.booking.service.impl;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.ktv.common.auth.UserContext;
import com.ktv.common.constant.BookingConstant;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.calc.BusinessHoursCalculator;
import com.ktv.transaction.booking.calc.RoomTimelineAssembler;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.gateway.BookingGateway;
import com.ktv.transaction.booking.mapper.BookingMapper;
import com.ktv.transaction.booking.persist.ReservationStatusStore;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.record.PreparedBooking;
import com.ktv.transaction.booking.record.ReservationStatus;
import com.ktv.transaction.booking.service.BookingService;
import com.ktv.transaction.booking.vo.BookingCreationStatusVO;
import com.ktv.transaction.booking.vo.BookingCreatedVO;
import com.ktv.transaction.booking.vo.BookingPrecheckVO;
import com.ktv.transaction.booking.vo.BookingStatusCountVO;
import com.ktv.transaction.booking.vo.BookingVO;
import com.ktv.transaction.client.RoomReadClient;
import com.ktv.transaction.client.RoomTypeReadClient;
import com.ktv.transaction.client.SetMealReadClient;
import com.ktv.transaction.client.StoreReadClient;
import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.RoomTypeReadDTO;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;
import com.ktv.transaction.order.entity.OrderDO;
import com.ktv.transaction.order.service.OrderService;
import com.ktv.transaction.util.PageSupport;
import com.ktv.transaction.util.StoreScope;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

import static com.ktv.common.constant.BookingConstant.BOOKING_STATUS_WHITELIST;
import static com.ktv.common.constant.BookingConstant.MAX_BOOKING_DAYS_AHEAD;
import static com.ktv.common.constant.BookingConstant.PAY_EXPIRE_MINUTES;
import static com.ktv.common.constant.BookingConstant.ROOM_ENABLED;
import static com.ktv.common.constant.BookingConstant.SET_MEAL_ON_SALE;
import static com.ktv.common.constant.BookingConstant.STORE_STATUS_OPEN;

/**
 * 预约业务实现：创建/取消/异步状态、预检报价、分页查询与取数校验都在这里收口；
 * 写库事务边界仍是 BookingTxService，写链路技术编排（策略/超时 MQ/降级）统一委托 BookingGateway。
 */
@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final BookingMapper bookingMapper;
    private final BookingGateway bookingGateway;
    private final SetMealReadClient setMealReadClient;
    private final RoomReadClient roomReadClient;
    private final StoreReadClient storeReadClient;
    private final RoomTypeReadClient roomTypeReadClient;
    private final OrderService orderService;
    private final ReservationStatusStore reservationStatusStore;

    // ===========================================================================
    // 一级方法：预约用例
    // ===========================================================================

    /** 创建预约：取数校验并构建待支付预约，写链路交给 BookingGateway。 */
    @Override
    public BookingCreateResult createBooking(Long customerId, BookingCreateDTO dto) {
        PreparedBooking prepared = prepare(dto);
        BookingDO booking = buildPendingBooking(customerId, prepared.roomId(), prepared.setMealId(),
                prepared.setMeal(), prepared.room(), prepared.store(), prepared.roomType(), dto.getStartTime());
        return bookingGateway.create(booking);
    }

    /** 只读预检/报价：复用 create 的取数与校验，再用冲突 SQL 只读判断可订。 */
    @Override
    public BookingPrecheckVO precheckBooking(Long customerId, BookingCreateDTO dto) {
        PreparedBooking prepared = prepare(dto);
        SetMealReadDTO setMeal = prepared.setMeal();
        RoomReadDTO room = prepared.room();
        StoreReadDTO store = prepared.store();
        RoomTypeReadDTO roomType = prepared.roomType();
        LocalDateTime endTime = dto.getStartTime().plusMinutes(setMeal.getDurationMinutes());
        if (bookingMapper.queryConflictCount(prepared.roomId(), dto.getStartTime(), endTime) > 0) {
            throw new BizException(ResultCode.BOOKING_TIME_CONFLICT);
        }
        return BookingPrecheckVO.builder()
                .storeId(store.getId())
                .storeName(store.getName())
                .roomId(prepared.roomId())
                .roomName(room.getName())
                .roomTypeId(room.getRoomTypeId())
                .roomTypeName(roomType.getName())
                .setMealId(prepared.setMealId())
                .setMealName(setMeal.getName())
                .startTime(dto.getStartTime())
                .endTime(endTime)
                .durationMinutes(setMeal.getDurationMinutes())
                .payableAmount(setMeal.getPriceAmount())
                .build();
    }

    /** V4 异步创建状态：DB 已存在优先 SUCCESS，其次 Redis FAILED/PENDING，非本人一律 40302。 */
    @Override
    public BookingCreationStatusVO getCreationStatus(Long customerId, String reservationId) {
        PageSupport.checkLoggedIn(customerId);
        Long bookingId;
        try {
            bookingId = Long.parseLong(reservationId);
        } catch (NumberFormatException ex) {
            throw new BizException(ResultCode.PARAM_ERROR, "reservationId必须为数字");
        }
        BookingDO booking = bookingMapper.selectById(bookingId);
        if (booking != null) {
            if (!Objects.equals(booking.getCustomerId(), customerId)) {
                throw new BizException(ResultCode.DATA_SCOPE_DENIED);
            }
            OrderDO order = orderService.getByBookingId(bookingId);
            if (order == null) {
                return BookingCreationStatusVO.failed(ResultCode.SYSTEM_ERROR.getCode(), "订单信息缺失");
            }
            return BookingCreationStatusVO.success(assembleVO(booking, order));
        }
        ReservationStatus status = reservationStatusStore.get(bookingId);
        if (status == null) {
            return BookingCreationStatusVO.pending();
        }
        if (!Objects.equals(status.customerId(), customerId)) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        if (ReservationStatusStore.STATUS_FAILED.equals(status.status())) {
            return BookingCreationStatusVO.failed(status.code(), status.message());
        }
        return BookingCreationStatusVO.pending();
    }

    /** 取消本人预约：先校验存在与归属，再经 BookingGateway 事务取消并清座位占位。 */
    @Override
    public void cancelBooking(Long customerId, Long bookingId) {
        BookingDO bookingDO = bookingMapper.selectById(bookingId);
        if (bookingDO == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (!bookingDO.getCustomerId().equals(customerId)) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        bookingGateway.cancel(bookingDO);
    }

    /** 本人预约分页。 */
    @Override
    public PageResult<BookingVO> pageMyBookings(Long customerId, Integer page, Integer size, String status) {
        PageSupport.checkLoggedIn(customerId);
        int normalizedPage = PageSupport.checkPage(page);
        int normalizedSize = PageSupport.checkPageSize(size);
        checkBookingStatus(status);
        long total = bookingMapper.countBookingPage(customerId, null, status, null);
        List<BookingVO> records = bookingMapper.selectBookingPage(
                customerId, null, status, null, PageSupport.rowsToSkip(normalizedPage, normalizedSize), normalizedSize);
        return new PageResult<>(records, total, normalizedPage, normalizedSize);
    }

    /** 本人预约详情，非本人 40302。 */
    @Override
    public BookingVO getMyBooking(Long customerId, Long bookingId) {
        PageSupport.checkLoggedIn(customerId);
        BookingVO booking = bookingMapper.selectBookingDetail(bookingId);
        if (booking == null) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
        if (!Objects.equals(booking.getCustomerId(), customerId)) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        return booking;
    }

    /** 本人预约状态计数，未出现状态为 0。 */
    @Override
    public BookingStatusCountVO getStatusCounts(Long customerId) {
        PageSupport.checkLoggedIn(customerId);
        BookingStatusCountVO counts = bookingMapper.countByCustomerStatus(customerId);
        return counts == null ? new BookingStatusCountVO() : counts;
    }

    /** 管理端预约分页，数据范围按登录身份收敛。 */
    @Override
    public PageResult<BookingVO> pageManageBookings(UserContext.LoginUser caller, Integer page, Integer size,
                                                    Long storeId, String status, LocalDate date) {
        Long scopedStoreId = StoreScope.allowedStoreId(caller, storeId);
        int normalizedPage = PageSupport.checkPage(page);
        int normalizedSize = PageSupport.checkPageSize(size);
        checkBookingStatus(status);
        long total = bookingMapper.countBookingPage(null, scopedStoreId, status, date);
        List<BookingVO> records = bookingMapper.selectBookingPage(
                null, scopedStoreId, status, date, PageSupport.rowsToSkip(normalizedPage, normalizedSize), normalizedSize);
        return new PageResult<>(records, total, normalizedPage, normalizedSize);
    }

    // ===========================================================================
    // 二级方法：取数校验 / 构建 / 响应组装
    // ===========================================================================

    /** create 与 precheck 共用：固定顺序 时间 → ID → 门店服务取数 → 可订规则。 */
    private PreparedBooking prepare(BookingCreateDTO dto) {
        checkStartTime(dto);
        Long roomId = parseId(dto.getRoomId(), "包厢ID");
        Long setMealId = parseId(dto.getSetMealId(), "套餐ID");

        SetMealReadDTO setMeal = setMealReadClient.requireById(setMealId);
        RoomReadDTO room = roomReadClient.requireById(roomId);
        StoreReadDTO store = storeReadClient.requireById(room.getStoreId());
        RoomTypeReadDTO roomType = roomTypeReadClient.requireById(room.getRoomTypeId());

        checkCanBook(dto, setMeal, room, store);
        return new PreparedBooking(roomId, setMealId, setMeal, room, store, roomType);
    }

    /** 开始时间必须是整分钟、未过去且不晚于 today+4。 */
    private void checkStartTime(BookingCreateDTO dto) {
        LocalDateTime startTime = dto.getStartTime();
        if (startTime.getSecond() != 0 || startTime.getNano() != 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "开始时间必须为整分钟");
        }
        LocalDateTime now = RoomTimelineAssembler.nowWithoutSeconds();
        if (startTime.isBefore(now)) {
            throw new BizException(ResultCode.BOOKING_START_IN_PAST);
        }
        if (startTime.toLocalDate().isAfter(now.toLocalDate().plusDays(MAX_BOOKING_DAYS_AHEAD))) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
    }

    private static Long parseId(String raw, String fieldName) {
        try {
            return Long.valueOf(raw);
        } catch (NumberFormatException ex) {
            throw new BizException(ResultCode.PARAM_ERROR, fieldName + "必须为数字");
        }
    }

    /** 套餐在售、适配房型、包厢启用、门店营业且整段预约落在营业时间内。 */
    private void checkCanBook(BookingCreateDTO dto, SetMealReadDTO setMeal, RoomReadDTO room, StoreReadDTO store) {
        if (!SET_MEAL_ON_SALE.equals(setMeal.getStatus())) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
        if (setMeal.getRoomTypeIds() == null || !setMeal.getRoomTypeIds().contains(room.getRoomTypeId())) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
        if (!ROOM_ENABLED.equals(room.getStatus())) {
            throw new BizException(ResultCode.STATUS_NOT_ALLOWED);
        }
        if (!STORE_STATUS_OPEN.equals(store.getStatus())) {
            throw new BizException(ResultCode.STORE_NOT_OPEN);
        }
        BusinessHoursCalculator.checkInsideOpenHours(store.getOpenTime(), store.getCloseTime(),
                dto.getStartTime(), dto.getStartTime().plusMinutes(setMeal.getDurationMinutes()));
    }

    private BookingDO buildPendingBooking(Long customerId, Long roomId, Long setMealId,
                                         SetMealReadDTO setMeal, RoomReadDTO room, StoreReadDTO store,
                                         RoomTypeReadDTO roomType, LocalDateTime startTime) {
        LocalDateTime endTime = startTime.plusMinutes(setMeal.getDurationMinutes());
        long id = IdWorker.getId();
        String bookingNo = "BK" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
                + String.format("%06d", id % 1_000_000L);
        return BookingDO.builder()
                .id(id)
                .bookingNo(bookingNo)
                .customerId(customerId)
                .storeId(store.getId())
                .storeName(store.getName())
                .roomId(roomId)
                .roomName(room.getName())
                .roomTypeId(room.getRoomTypeId())
                .roomTypeName(roomType.getName())
                .setMealId(setMealId)
                .setMealName(setMeal.getName())
                .packagePrice(setMeal.getPriceAmount())
                .durationMinutes(setMeal.getDurationMinutes())
                .startTime(startTime)
                .endTime(endTime)
                .bookingStatus(BookingConstant.BOOKING_PENDING_PAYMENT)
                .expiresAt(LocalDateTime.now().plusMinutes(PAY_EXPIRE_MINUTES))
                .build();
    }

    private BookingCreatedVO assembleVO(BookingDO booking, OrderDO order) {
        return BookingCreatedVO.builder()
                .bookingId(booking.getId())
                .bookingNo(booking.getBookingNo())
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .bookingStatus(booking.getBookingStatus())
                .paymentStatus(order.getPaymentStatus())
                .startTime(booking.getStartTime())
                .endTime(booking.getEndTime())
                .expiresAt(booking.getExpiresAt())
                .payableAmount(order.getPayableAmount())
                .build();
    }

    private static void checkBookingStatus(String status) {
        if (status != null && !BOOKING_STATUS_WHITELIST.contains(status)) {
            throw new BizException(ResultCode.PARAM_ERROR);
        }
    }
}
