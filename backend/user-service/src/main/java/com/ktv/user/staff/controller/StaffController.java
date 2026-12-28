package com.ktv.user.staff.controller;

import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.common.auth.UserContext;
import com.ktv.user.staff.dto.StaffQueryDTO;
import com.ktv.user.staff.dto.StaffSaveDTO;
import com.ktv.user.staff.dto.StaffUpdateDTO;
import com.ktv.user.staff.service.StaffManageService;
import com.ktv.user.staff.vo.StaffVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/staff")
@RequiredArgsConstructor
public class StaffController {

    private final StaffManageService staffManageService;

    /** 当前登录员工（拦截器验证用）。 */
    @GetMapping("/me")
    public Result<UserContext.LoginUser> me() {
        return Result.ok(UserContext.get());
    }

    /** 创建员工（仅总部 role=1）。 */
    @PostMapping
    public Result<Long> create(@Valid @RequestBody StaffSaveDTO dto) {
        return Result.ok(staffManageService.create(dto));
    }

    /** 员工分页（总部看全部；门店账号只看本店，业务待实现）。 */
    @GetMapping
    public Result<PageResult<StaffVO>> page(@Valid StaffQueryDTO query) {
        return Result.ok(staffManageService.page(query));
    }

    @GetMapping("/{id}")
    public Result<StaffVO> detail(@PathVariable Long id) {
        return Result.ok(staffManageService.detail(id));
    }

    /** 局部更新；禁用员工 = status 传 DISABLED。 */
    @PatchMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody StaffUpdateDTO dto) {
        staffManageService.update(id, dto);
        return Result.ok();
    }
}
