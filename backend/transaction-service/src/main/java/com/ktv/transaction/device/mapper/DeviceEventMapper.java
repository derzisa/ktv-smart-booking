package com.ktv.transaction.device.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ktv.transaction.device.entity.DeviceEventDO;
import com.ktv.transaction.device.vo.DeviceEventVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DeviceEventMapper extends BaseMapper<DeviceEventDO> {

    List<DeviceEventVO> selectDeviceEventList(@Param("customerId") Long customerId,
                                              @Param("storeId") Long storeId,
                                              @Param("bookingId") Long bookingId);

    int insertOpenDoorEvent(@Param("id") Long id,
                            @Param("bookingId") Long bookingId,
                            @Param("roomId") Long roomId,
                            @Param("idempotencyKey") String idempotencyKey);
}