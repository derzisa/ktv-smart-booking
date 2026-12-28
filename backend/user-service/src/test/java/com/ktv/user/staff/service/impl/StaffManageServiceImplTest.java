package com.ktv.user.staff.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.auth.UserContext;
import com.ktv.user.staff.dto.StaffQueryDTO;
import com.ktv.user.staff.dto.StaffSaveDTO;
import com.ktv.user.staff.dto.StaffUpdateDTO;
import com.ktv.user.staff.entity.StaffAccountDO;
import com.ktv.user.staff.mapper.StaffAccountMapper;
import com.ktv.user.staff.vo.StaffVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StaffManageServiceImplTest {

    private StaffAccountMapper mapper;
    private StaffManageServiceImpl service;

    @BeforeEach
    void setUp() {
        // 纯单测无 MyBatis 上下文：初始化实体元数据，Lambda 列名与参数才能解析
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "test"), StaffAccountDO.class);
        mapper = mock(StaffAccountMapper.class);
        service = new StaffManageServiceImpl(mapper, new BCryptPasswordEncoder(4));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private void loginAsHeadquarter() {
        UserContext.set(new UserContext.LoginUser(1L, "STAFF", 1, null));
    }

    private void loginAsStore(Long storeId) {
        UserContext.set(new UserContext.LoginUser(2L, "STAFF", 2, storeId));
    }

    private static StaffSaveDTO saveDTO(int role, Long storeId) {
        StaffSaveDTO dto = new StaffSaveDTO();
        dto.setPhone("13900000001");
        dto.setPassword("secret123");
        dto.setName("测试员工");
        dto.setRole(role);
        dto.setStoreId(storeId);
        return dto;
    }

    private static StaffAccountDO staff(long id, int role, Long storeId, String status) {
        StaffAccountDO staff = new StaffAccountDO();
        staff.setId(id);
        staff.setPhone("1390000000" + id);
        staff.setRole(role);
        staff.setStoreId(storeId);
        staff.setStatus(status);
        return staff;
    }

    private static BizException biz(Runnable action) {
        return assertThrows(BizException.class, action::run);
    }

    // ---------- create ----------

    @Test
    void createStoreStaffEncodesPasswordAndReturnsId() {
        loginAsHeadquarter();
        when(mapper.selectCount(any())).thenReturn(0L);
        when(mapper.insert(any(StaffAccountDO.class))).thenAnswer(inv -> {
            StaffAccountDO s = inv.getArgument(0);
            s.setId(100L);
            return 1;
        });

        Long id = service.create(saveDTO(2, 9L));

        assertEquals(100L, id);
        ArgumentCaptor<StaffAccountDO> captor = ArgumentCaptor.forClass(StaffAccountDO.class);
        verify(mapper).insert(captor.capture());
        assertEquals("ACTIVE", captor.getValue().getStatus());
        assertTrue(new BCryptPasswordEncoder().matches("secret123", captor.getValue().getPassword()));
    }

    @Test
    void createStoreStaffWithoutStoreIdRejected() {
        loginAsHeadquarter();
        assertEquals(40001, biz(() -> service.create(saveDTO(2, null))).getResultCode().getCode());
    }

    @Test
    void createHeadquarterWithStoreIdRejected() {
        loginAsHeadquarter();
        assertEquals(40001, biz(() -> service.create(saveDTO(1, 9L))).getResultCode().getCode());
    }

    @Test
    void createByStoreAccountForbidden() {
        loginAsStore(9L);
        assertEquals(40301, biz(() -> service.create(saveDTO(2, 9L))).getResultCode().getCode());
    }

    @Test
    void createDuplicatePhoneRejectedByPrecheck() {
        loginAsHeadquarter();
        when(mapper.selectCount(any())).thenReturn(1L);

        assertEquals(40904, biz(() -> service.create(saveDTO(1, null))).getResultCode().getCode());
        verify(mapper, never()).insert(any(StaffAccountDO.class));
    }

    @Test
    void createDuplicatePhoneCaughtByUniqueIndex() {
        loginAsHeadquarter();
        when(mapper.selectCount(any())).thenReturn(0L);
        when(mapper.insert(any(StaffAccountDO.class))).thenThrow(new DuplicateKeyException("uk_phone"));

        assertEquals(40904, biz(() -> service.create(saveDTO(1, null))).getResultCode().getCode());
    }

    // ---------- page ----------

    @Test
    void pageByStoreAccountForcesOwnStore() {
        loginAsStore(100L);
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<StaffAccountDO> p = inv.getArgument(0);
            p.setRecords(List.of());
            p.setTotal(0);
            return p;
        });
        StaffQueryDTO query = new StaffQueryDTO();
        query.setStoreId(999L); // 门店账号传入他店，应被覆盖

        service.page(query);

        ArgumentCaptor<Wrapper<StaffAccountDO>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(Page.class), captor.capture());
        AbstractWrapper<?, ?, ?> wrapper = (AbstractWrapper<?, ?, ?>) captor.getValue();
        wrapper.getSqlSegment();
        Collection<Object> values = wrapper.getParamNameValuePairs().values();
        assertTrue(values.contains(100L), "values=" + values);
        assertFalse(values.contains(999L));
    }

    @Test
    void pageByHeadquarterCanFilterOtherStore() {
        loginAsHeadquarter();
        when(mapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<StaffAccountDO> p = inv.getArgument(0);
            p.setRecords(List.of());
            p.setTotal(0);
            return p;
        });
        StaffQueryDTO query = new StaffQueryDTO();
        query.setStoreId(999L);

        service.page(query);

        ArgumentCaptor<Wrapper<StaffAccountDO>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(mapper).selectPage(any(Page.class), captor.capture());
        AbstractWrapper<?, ?, ?> wrapper = (AbstractWrapper<?, ?, ?>) captor.getValue();
        wrapper.getSqlSegment();
        Collection<Object> values = wrapper.getParamNameValuePairs().values();
        assertTrue(values.contains(999L), "values=" + values);
    }

    // ---------- detail ----------

    @Test
    void detailOtherStoreForbidden() {
        loginAsStore(100L);
        when(mapper.selectById(any())).thenReturn(staff(7L, 2, 200L, "ACTIVE"));

        assertEquals(40302, biz(() -> service.detail(7L)).getResultCode().getCode());
    }

    @Test
    void detailHeadquarterSeenByStoreForbidden() {
        loginAsStore(100L);
        when(mapper.selectById(any())).thenReturn(staff(1L, 1, null, "ACTIVE"));

        assertEquals(40302, biz(() -> service.detail(1L)).getResultCode().getCode());
    }

    @Test
    void detailOwnStoreReturnsVoWithoutPassword() {
        loginAsStore(100L);
        StaffAccountDO staff = staff(7L, 2, 100L, "ACTIVE");
        staff.setPassword("hash-should-not-leak");
        when(mapper.selectById(any())).thenReturn(staff);

        StaffVO vo = service.detail(7L);

        assertEquals(7L, vo.getId());
        assertEquals(100L, vo.getStoreId());
    }

    @Test
    void detailMissingStaffNotFound() {
        loginAsHeadquarter();
        when(mapper.selectById(any())).thenReturn(null);

        assertEquals(40401, biz(() -> service.detail(9L)).getResultCode().getCode());
    }

    // ---------- update ----------

    @Test
    void updateByStoreAccountForbidden() {
        loginAsStore(100L);
        StaffUpdateDTO dto = new StaffUpdateDTO();
        dto.setName("新名字");

        assertEquals(40301, biz(() -> service.update(7L, dto)).getResultCode().getCode());
    }

    @Test
    void updateHeadquarterWithStoreIdRejected() {
        loginAsHeadquarter();
        when(mapper.selectById(any())).thenReturn(staff(1L, 1, null, "ACTIVE"));
        StaffUpdateDTO dto = new StaffUpdateDTO();
        dto.setStoreId(9L);

        assertEquals(40001, biz(() -> service.update(1L, dto)).getResultCode().getCode());
    }

    @Test
    void disableLastActiveHeadquarterRejected() {
        loginAsHeadquarter();
        when(mapper.selectById(any())).thenReturn(staff(1L, 1, null, "ACTIVE"));
        when(mapper.selectCount(any())).thenReturn(0L);
        StaffUpdateDTO dto = new StaffUpdateDTO();
        dto.setStatus("DISABLED");

        assertEquals(40902, biz(() -> service.update(1L, dto)).getResultCode().getCode());
        verify(mapper, never()).updateById(any(StaffAccountDO.class));
    }

    @Test
    void disableHeadquarterWhenOtherActiveExistsAllowed() {
        loginAsHeadquarter();
        when(mapper.selectById(any())).thenReturn(staff(1L, 1, null, "ACTIVE"));
        when(mapper.selectCount(any())).thenReturn(1L);
        when(mapper.updateById(any(StaffAccountDO.class))).thenReturn(1);
        StaffUpdateDTO dto = new StaffUpdateDTO();
        dto.setStatus("DISABLED");

        service.update(1L, dto);

        verify(mapper).updateById(any(StaffAccountDO.class));
    }

    @Test
    void idempotentDisableOfAlreadyDisabledHeadquarterAllowed() {
        loginAsHeadquarter();
        when(mapper.selectById(any())).thenReturn(staff(1L, 1, null, "DISABLED"));
        when(mapper.updateById(any(StaffAccountDO.class))).thenReturn(1);
        StaffUpdateDTO dto = new StaffUpdateDTO();
        dto.setStatus("DISABLED");

        service.update(1L, dto);

        verify(mapper).updateById(any(StaffAccountDO.class));
    }

    @Test
    void emptyPatchRejected() {
        loginAsHeadquarter();
        when(mapper.selectById(any())).thenReturn(staff(2L, 2, 9L, "ACTIVE"));

        assertEquals(40001, biz(() -> service.update(2L, new StaffUpdateDTO())).getResultCode().getCode());
    }

    @Test
    void updateMissingStaffNotFound() {
        loginAsHeadquarter();
        when(mapper.selectById(any())).thenReturn(null);
        StaffUpdateDTO dto = new StaffUpdateDTO();
        dto.setName("x");

        assertEquals(40401, biz(() -> service.update(9L, dto)).getResultCode().getCode());
    }
}