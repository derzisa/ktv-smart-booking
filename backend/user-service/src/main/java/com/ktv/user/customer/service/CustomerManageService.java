package com.ktv.user.customer.service;

import com.ktv.common.result.PageResult;
import com.ktv.user.customer.dto.CustomerQueryDTO;
import com.ktv.user.customer.dto.CustomerStatusDTO;
import com.ktv.user.customer.vo.CustomerVO;

/**
 * 顾客账号管理（管理端）。顾客由 C 端自注册，管理端只查与禁用/解禁，不提供新增与删除。
 * 业务规则见 docs/api/draft-user-management.md。
 */
public interface CustomerManageService {

    PageResult<CustomerVO> page(CustomerQueryDTO query);

    CustomerVO detail(Long id);

    /** 禁用/解禁；门店员工与总部均可操作（数据规则见草案）。 */
    void updateStatus(Long id, CustomerStatusDTO dto);
}
