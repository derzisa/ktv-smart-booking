package com.ktv.user.customer.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ktv.common.enums.AccountType;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.common.auth.UserContext;
import com.ktv.user.customer.dto.CustomerQueryDTO;
import com.ktv.user.customer.dto.CustomerStatusDTO;
import com.ktv.user.customer.entity.CustomerAccountDO;
import com.ktv.user.customer.mapper.CustomerAccountMapper;
import com.ktv.user.customer.service.CustomerManageService;
import com.ktv.user.customer.vo.CustomerVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Objects;

/**
 * 顾客管理（openapi v1.4.0）：任何 STAFF 可查/禁用/解禁，不提供新增与删除。
 * 顾客数据不分门店；VO 不含 password / wechatOpenid。
 */
@Service
@RequiredArgsConstructor
public class CustomerManageServiceImpl implements CustomerManageService {

    private final CustomerAccountMapper customerAccountMapper;

    @Override
    public PageResult<CustomerVO> page(CustomerQueryDTO query) {
        requireStaff();

        Page<CustomerAccountDO> page = new Page<>(query.getPage(), query.getSize());
        LambdaQueryWrapper<CustomerAccountDO> wrapper = new LambdaQueryWrapper<CustomerAccountDO>()
                .like(StringUtils.hasText(query.getPhone()), CustomerAccountDO::getPhone, query.getPhone())
                .eq(StringUtils.hasText(query.getStatus()), CustomerAccountDO::getStatus, query.getStatus())
                .orderByDesc(CustomerAccountDO::getCreatedAt);

        Page<CustomerAccountDO> result = customerAccountMapper.selectPage(page, wrapper);
        List<CustomerVO> vos = result.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(vos, result.getTotal(), query.getPage(), query.getSize());
    }

    @Override
    public CustomerVO detail(Long id) {
        requireStaff();
        CustomerAccountDO customer = customerAccountMapper.selectById(id);
        if (customer == null) {
            throw new BizException(ResultCode.NOT_FOUND, "顾客不存在");
        }
        return toVO(customer);
    }

    @Override
    public void updateStatus(Long id, CustomerStatusDTO dto) {
        requireStaff();
        CustomerAccountDO customer = customerAccountMapper.selectById(id);
        if (customer == null) {
            throw new BizException(ResultCode.NOT_FOUND, "顾客不存在");
        }
        if (Objects.equals(customer.getStatus(), dto.getStatus())) {
            return; // 重复设置同值视为成功（幂等）
        }
        CustomerAccountDO update = new CustomerAccountDO();
        update.setId(id);
        update.setStatus(dto.getStatus());
        if (customerAccountMapper.updateById(update) <= 0) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "修改顾客状态失败");
        }
    }

    private CustomerVO toVO(CustomerAccountDO customer) {
        CustomerVO vo = new CustomerVO();
        BeanUtils.copyProperties(customer, vo);
        return vo;
    }

    private UserContext.LoginUser requireStaff() {
        UserContext.LoginUser user = UserContext.get();
        if (user == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        if (!AccountType.STAFF.getType().equals(user.accountType())) {
            throw new BizException(ResultCode.FORBIDDEN, "仅员工账号可访问管理端接口");
        }
        return user;
    }
}