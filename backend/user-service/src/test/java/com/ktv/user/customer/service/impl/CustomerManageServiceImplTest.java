package com.ktv.user.customer.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.common.auth.UserContext;
import com.ktv.user.customer.dto.CustomerQueryDTO;
import com.ktv.user.customer.dto.CustomerStatusDTO;
import com.ktv.user.customer.entity.CustomerAccountDO;
import com.ktv.user.customer.mapper.CustomerAccountMapper;
import com.ktv.user.customer.vo.CustomerVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerManageServiceImplTest {

    private CustomerAccountMapper mapper;
    private CustomerManageServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(CustomerAccountMapper.class);
        service = new CustomerManageServiceImpl(mapper);
        UserContext.set(new UserContext.LoginUser(2L, "STAFF", 2, 100L));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private static CustomerAccountDO customer(long id, String status) {
        CustomerAccountDO customer = new CustomerAccountDO();
        customer.setId(id);
        customer.setPhone("1380000000" + id);
        customer.setNickname("顾客" + id);
        customer.setPassword("hash-should-not-leak");
        customer.setWechatOpenid("openid-should-not-leak");
        customer.setStatus(status);
        return customer;
    }

    private static CustomerStatusDTO status(String value) {
        CustomerStatusDTO dto = new CustomerStatusDTO();
        dto.setStatus(value);
        return dto;
    }

    @Test
    void pageReturnsVoWithoutSecretFields() {
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<CustomerAccountDO> p = inv.getArgument(0);
            p.setRecords(List.of(customer(5L, "ACTIVE")));
            p.setTotal(1);
            return p;
        });

        PageResult<CustomerVO> result = service.page(new CustomerQueryDTO());

        assertEquals(1, result.getTotal());
        CustomerVO vo = result.getRecords().get(0);
        assertEquals(5L, vo.getId());
        assertEquals("顾客5", vo.getNickname());
    }

    @Test
    void customerAccountTypeForbidden() {
        UserContext.set(new UserContext.LoginUser(3L, "CUSTOMER", null, null));

        BizException ex = assertThrows(BizException.class, () -> service.page(new CustomerQueryDTO()));
        assertEquals(40301, ex.getResultCode().getCode());
    }

    @Test
    void detailMissingCustomerNotFound() {
        when(mapper.selectById(any())).thenReturn(null);

        BizException ex = assertThrows(BizException.class, () -> service.detail(9L));
        assertEquals(ResultCode.NOT_FOUND.getCode(), ex.getResultCode().getCode());
    }

    @Test
    void detailReturnsVo() {
        when(mapper.selectById(any())).thenReturn(customer(5L, "ACTIVE"));

        CustomerVO vo = service.detail(5L);

        assertEquals(5L, vo.getId());
        assertEquals("ACTIVE", vo.getStatus());
    }

    @Test
    void updateStatusIsIdempotentWhenValueUnchanged() {
        when(mapper.selectById(any())).thenReturn(customer(5L, "ACTIVE"));

        service.updateStatus(5L, status("ACTIVE"));

        verify(mapper, never()).updateById(any(CustomerAccountDO.class));
    }

    @Test
    void updateStatusDisablesCustomer() {
        when(mapper.selectById(any())).thenReturn(customer(5L, "ACTIVE"));
        when(mapper.updateById(any(CustomerAccountDO.class))).thenReturn(1);

        service.updateStatus(5L, status("DISABLED"));

        verify(mapper).updateById(any(CustomerAccountDO.class));
    }

    @Test
    void updateStatusMissingCustomerNotFound() {
        when(mapper.selectById(any())).thenReturn(null);

        BizException ex = assertThrows(BizException.class, () -> service.updateStatus(9L, status("DISABLED")));
        assertEquals(40401, ex.getResultCode().getCode());
    }
}