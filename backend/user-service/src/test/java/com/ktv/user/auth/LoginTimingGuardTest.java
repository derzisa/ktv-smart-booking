package com.ktv.user.auth;

import com.ktv.common.exception.BizException;
import com.ktv.user.auth.dto.LoginDTO;
import com.ktv.user.auth.dto.StaffLoginDTO;
import com.ktv.common.auth.JwtUtil;
import com.ktv.user.customer.mapper.CustomerAccountMapper;
import com.ktv.user.customer.service.impl.CustomerServiceImpl;
import com.ktv.user.staff.mapper.StaffAccountMapper;
import com.ktv.user.staff.service.impl.StaffLoginServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 时间侧信道防护：账号不存在时也必须执行一次 BCrypt 比对（假哈希），再抛 40103。 */
class LoginTimingGuardTest {

    @Test
    void customerLoginRunsDummyHashWhenAccountMissing() {
        CustomerAccountMapper mapper = mock(CustomerAccountMapper.class);
        BCryptPasswordEncoder encoder = mock(BCryptPasswordEncoder.class);
        JwtUtil jwtUtil = mock(JwtUtil.class);
        when(mapper.selectOne(any())).thenReturn(null);
        when(encoder.matches(any(), anyString())).thenReturn(false);

        CustomerServiceImpl service = new CustomerServiceImpl(mapper, encoder, jwtUtil);
        LoginDTO dto = new LoginDTO();
        dto.setPhone("13800009999");
        dto.setPassword("whatever1");

        BizException ex = assertThrows(BizException.class, () -> service.login(dto));

        assertEquals(40103, ex.getResultCode().getCode());
        ArgumentCaptor<String> encoded = ArgumentCaptor.forClass(String.class);
        verify(encoder).matches(any(), encoded.capture());
        assertTrue(encoded.getValue().startsWith("$2a$10$"), "应使用 cost 10 的假哈希");
        verifyNoInteractions(jwtUtil);
    }

    @Test
    void staffLoginRunsDummyHashWhenAccountMissing() {
        StaffAccountMapper mapper = mock(StaffAccountMapper.class);
        BCryptPasswordEncoder encoder = mock(BCryptPasswordEncoder.class);
        JwtUtil jwtUtil = mock(JwtUtil.class);
        when(mapper.selectOne(any())).thenReturn(null);
        when(encoder.matches(any(), anyString())).thenReturn(false);

        StaffLoginServiceImpl service = new StaffLoginServiceImpl(jwtUtil, mapper, encoder);
        StaffLoginDTO dto = new StaffLoginDTO("13900009999", "whatever1");

        BizException ex = assertThrows(BizException.class, () -> service.login(dto));

        assertEquals(40103, ex.getResultCode().getCode());
        ArgumentCaptor<String> encoded = ArgumentCaptor.forClass(String.class);
        verify(encoder).matches(any(), encoded.capture());
        assertTrue(encoded.getValue().startsWith("$2a$10$"), "应使用 cost 10 的假哈希");
        verifyNoInteractions(jwtUtil);
    }
}