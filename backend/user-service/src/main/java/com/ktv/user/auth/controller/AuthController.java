package com.ktv.user.auth.controller;

import com.ktv.common.result.Result;
import com.ktv.user.auth.dto.LoginDTO;
import com.ktv.user.auth.dto.RegisterDTO;
import com.ktv.user.auth.dto.StaffLoginDTO;
import com.ktv.user.auth.vo.LoginVO;
import com.ktv.user.customer.service.CustomerService;
import com.ktv.user.staff.service.StaffLoginService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final StaffLoginService staffLoginService;
    private final CustomerService customerService;

    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegisterDTO dto) {
        customerService.register(dto);
        return Result.ok();
    }

    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginDTO dto) {
        return Result.ok(customerService.login(dto));
    }

    @PostMapping("/staff/login")
    public Result<LoginVO> staffLogin(@Valid @RequestBody StaffLoginDTO dto) {
        return Result.ok(staffLoginService.login(dto));
    }
}
