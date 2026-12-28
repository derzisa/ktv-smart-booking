package com.ktv.transaction.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ktv.transaction.booking.entity.BookingDO;
import com.ktv.transaction.booking.vo.BookingStatusCountVO;
import com.ktv.transaction.booking.vo.BookingVO;
import com.ktv.transaction.booking.vo.OccupiedIntervalVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface BookingMapper extends BaseMapper<BookingDO> {
    int queryConflictCount(@Param("roomId") Long roomId,
                           @Param("newStart") LocalDateTime newStart,
                           @Param("newEnd") LocalDateTime newEnd);

    int confirmPending(@Param("bookingId") Long bookingId);


    int cancelPendingOrConfirmed(@Param("bookingId") Long bookingId);

    int expirePending(@Param("bookingId") Long bookingId);

    int startConfirmed(@Param("bookingId") Long bookingId);

    int completeInUse(@Param("bookingId") Long bookingId);

    List<BookingDO> selectTimeoutCandidates();

    List<BookingDO> selectStartCandidates();

    List<BookingDO> selectEndCandidates();

    List<OccupiedIntervalVO> queryOccupiedByRoomAndWindow(@Param("roomId") Long roomId,
                                                          @Param("windowStart") LocalDateTime windowStart,
                                                          @Param("windowEnd") LocalDateTime windowEnd);

    List<BookingDO> queryOccupiedByStoreAndWindow(@Param("storeId") Long storeId,
                                                  @Param("windowStart") LocalDateTime windowStart,
                                                  @Param("windowEnd") LocalDateTime windowEnd);

    long countBookingPage(@Param("customerId") Long customerId,
                          @Param("storeId") Long storeId,
                          @Param("status") String status,
                          @Param("date") LocalDate date);

    List<BookingVO> selectBookingPage(@Param("customerId") Long customerId,
                                      @Param("storeId") Long storeId,
                                      @Param("status") String status,
                                      @Param("date") LocalDate date,
                                      @Param("offset") long offset,
                                      @Param("limit") int limit);

    BookingVO selectBookingDetail(@Param("bookingId") Long bookingId);

    BookingStatusCountVO countByCustomerStatus(@Param("customerId") Long customerId);

    /**
     * V3 座位表重建用：查出所有有效占用（口径与 queryConflictCount 一致）。
     * 只读新增查询，不影响既有冲突判定。
     */
    List<BookingDO> selectEffectiveSeats();
}
