package com.ktv.transaction.device.service.impl;

import com.ktv.common.auth.UserContext;
import com.ktv.common.enums.AccountType;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.util.StoreScope;
import com.ktv.transaction.device.mapper.DeviceEventMapper;
import com.ktv.transaction.device.service.DeviceEventService;
import com.ktv.transaction.device.vo.DeviceEventVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DeviceEventServiceImpl implements DeviceEventService {

    private final DeviceEventMapper deviceEventMapper;

    @Override
    public List<DeviceEventVO> list(UserContext.LoginUser caller, Long bookingId, Long storeId) {
        requireLogin(caller);
        Long customerId = null;
        Long storeFilter = null;
        if (AccountType.CUSTOMER.getType().equals(caller.accountType())) {
            customerId = caller.id();
        } else if (AccountType.STAFF.getType().equals(caller.accountType())) {
            storeFilter = StoreScope.allowedStoreId(caller, storeId);
        } else {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        return deviceEventMapper.selectDeviceEventList(customerId, storeFilter, bookingId);
    }

    private void requireLogin(UserContext.LoginUser caller) {
        if (caller == null || caller.id() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
    }
}
