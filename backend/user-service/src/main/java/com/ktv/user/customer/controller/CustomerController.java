package com.ktv.user.customer.controller;

import com.ktv.common.result.PageResult;
import com.ktv.common.result.Result;
import com.ktv.user.customer.dto.CustomerQueryDTO;
import com.ktv.user.customer.dto.CustomerStatusDTO;
import com.ktv.user.customer.service.CustomerManageService;
import com.ktv.user.customer.vo.CustomerVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理端顾客查询与禁用；顾客由 C 端自注册，不在此新增/删除。 */
@RestController
@RequestMapping("/api/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerManageService customerManageService;

    @GetMapping
    public Result<PageResult<CustomerVO>> page(@Valid CustomerQueryDTO query) {
        return Result.ok(customerManageService.page(query));
    }

    @GetMapping("/{id}")
    public Result<CustomerVO> detail(@PathVariable Long id) {
        return Result.ok(customerManageService.detail(id));
    }

    /** 禁用/解禁顾客。 */
    @PatchMapping("/{id}/status")
    public Result<Void> updateStatus(@PathVariable Long id, @Valid @RequestBody CustomerStatusDTO dto) {
        customerManageService.updateStatus(id, dto);
        return Result.ok();
    }
}
