package com.ktv.transaction.device.service.impl;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.transaction.device.mapper.DeviceEventMapper;
import com.ktv.transaction.device.vo.DeviceEventVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeviceEventServiceImplTest {

    private DeviceEventMapper deviceEventMapper;
    private DeviceEventServiceImpl deviceEventService;

    @BeforeEach
    void setUp() {
        deviceEventMapper = mock(DeviceEventMapper.class);
        deviceEventService = new DeviceEventServiceImpl(deviceEventMapper);
    }

    @Test
    @DisplayName("顾客只查本人事件，空表返回空数组")
    void customerScopeAndEmptyResult() {
        UserContext.LoginUser customer = new UserContext.LoginUser(7001L, "CUSTOMER", null, null);
        when(deviceEventMapper.selectDeviceEventList(7001L, null, null)).thenReturn(List.of());

        List<DeviceEventVO> result = deviceEventService.list(customer, null, null);

        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("门店员工强制本店；传别店 40302")
    void storeStaffScope() {
        UserContext.LoginUser storeStaff = new UserContext.LoginUser(1L, "STAFF", 2, 1001L);
        when(deviceEventMapper.selectDeviceEventList(null, 1001L, 88L))
                .thenReturn(List.of(new DeviceEventVO()));

        List<DeviceEventVO> result = deviceEventService.list(storeStaff, 88L, null);

        assertEquals(1, result.size());
        verify(deviceEventMapper).selectDeviceEventList(null, 1001L, 88L);
        BizException denied = assertThrows(BizException.class,
                () -> deviceEventService.list(storeStaff, null, 2002L));
        assertEquals(ResultCode.DATA_SCOPE_DENIED, denied.getResultCode());
    }

    @Test
    @DisplayName("总部可按门店筛选；未知账号类型 40301")
    void headquarterScopeAndRoleValidation() {
        UserContext.LoginUser headquarter = new UserContext.LoginUser(2L, "STAFF", 1, null);
        when(deviceEventMapper.selectDeviceEventList(null, 1001L, null)).thenReturn(List.of());

        deviceEventService.list(headquarter, null, 1001L);

        verify(deviceEventMapper).selectDeviceEventList(null, 1001L, null);
        UserContext.LoginUser unknown = new UserContext.LoginUser(3L, "OTHER", 1, null);
        BizException denied = assertThrows(BizException.class,
                () -> deviceEventService.list(unknown, null, null));
        assertEquals(ResultCode.FORBIDDEN, denied.getResultCode());
    }

    @Test
    @DisplayName("未登录 40101")
    void loginValidation() {
        BizException anonymous = assertThrows(BizException.class,
                () -> deviceEventService.list(null, null, null));

        assertEquals(ResultCode.UNAUTHORIZED, anonymous.getResultCode());
        verifyNoInteractions(deviceEventMapper);
    }
}
