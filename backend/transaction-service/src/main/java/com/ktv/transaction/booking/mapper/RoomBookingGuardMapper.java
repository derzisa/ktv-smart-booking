package com.ktv.transaction.booking.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ktv.transaction.booking.entity.RoomBookingGuardDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RoomBookingGuardMapper extends BaseMapper<RoomBookingGuardDO> {
    @Select("SELECT room_id FROM room_booking_guard WHERE room_id = #{roomId} FOR UPDATE")
    Long lockByRoomId(@Param("roomId") Long roomId);
}