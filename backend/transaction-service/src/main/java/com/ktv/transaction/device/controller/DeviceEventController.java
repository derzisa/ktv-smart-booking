package com.ktv.transaction.device.controller;

import com.ktv.common.auth.UserContext;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.Result;
import com.ktv.transaction.device.service.DeviceEventService;
import com.ktv.transaction.device.vo.DeviceEventVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/device-events")
@RequiredArgsConstructor
public class DeviceEventController {

    private final DeviceEventService deviceEventService;

    @GetMapping
    public Result<List<DeviceEventVO>> list(
            @RequestParam(value = "bookingId", required = false) Long bookingId,
            @RequestParam(value = "storeId", required = false) Long storeId) {
        UserContext.LoginUser loginUser = UserContext.get();
        if (loginUser == null || loginUser.id() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.ok(deviceEventService.list(loginUser, bookingId, storeId));
    }
}
