package com.ktv.transaction.booking.service;

import com.ktv.common.auth.UserContext;
import com.ktv.common.result.PageResult;
import com.ktv.transaction.booking.dto.BookingCreateDTO;
import com.ktv.transaction.booking.record.BookingCreateResult;
import com.ktv.transaction.booking.vo.BookingCreationStatusVO;
import com.ktv.transaction.booking.vo.BookingPrecheckVO;
import com.ktv.transaction.booking.vo.BookingStatusCountVO;
import com.ktv.transaction.booking.vo.BookingVO;

import java.time.LocalDate;

/** 预约业务门面：对外只暴露预约用例，数据访问由 BookingMapper 完成。 */
public interface BookingService {

    /** 创建预约；默认同步落库，async+MQ 可用时返回 reservationId 供 202 受理。 */
    BookingCreateResult createBooking(Long customerId, BookingCreateDTO dto);

    /** 只读预检/报价：不写库、不占座、不发 MQ。 */
    BookingPrecheckVO precheckBooking(Long customerId, BookingCreateDTO dto);

    /** V4 异步创建状态：DB 存在优先 SUCCESS，其次 Redis FAILED/PENDING。 */
    BookingCreationStatusVO getCreationStatus(Long customerId, String reservationId);

    /** 取消本人预约，并由事务同步关闭订单。 */
    void cancelBooking(Long customerId, Long bookingId);

    /** 本人预约分页。 */
    PageResult<BookingVO> pageMyBookings(Long customerId, Integer page, Integer size, String status);

    /** 本人预约状态计数，未出现状态为 0。 */
    BookingStatusCountVO getStatusCounts(Long customerId);

    /** 本人预约详情，非本人 40302。 */
    BookingVO getMyBooking(Long customerId, Long bookingId);

    /** 管理端预约分页，数据范围按登录身份收敛。 */
    PageResult<BookingVO> pageManageBookings(UserContext.LoginUser caller, Integer page, Integer size,
                                             Long storeId, String status, LocalDate date);
}
