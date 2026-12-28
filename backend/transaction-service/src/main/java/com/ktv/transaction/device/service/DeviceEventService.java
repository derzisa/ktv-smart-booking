package com.ktv.transaction.device.service;

import com.ktv.common.auth.UserContext;
import com.ktv.transaction.device.vo.DeviceEventVO;

import java.util.List;

public interface DeviceEventService {

    /**
     * 开门事件查询；顾客限本人，员工按角色限定门店。
     *
     * @param caller    当前登录身份
     * @param bookingId 预约筛选，可空
     * @param storeId   门店筛选，可空；门店账号强制本店
     * @return 权限范围内的事件
     */
    List<DeviceEventVO> list(UserContext.LoginUser caller, Long bookingId, Long storeId);
}
