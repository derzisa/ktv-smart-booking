package com.ktv.user.staff.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.ktv.common.constant.LoginConstant;
import com.ktv.common.enums.AccountType;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.user.auth.dto.LoginDTO;
import com.ktv.user.auth.dto.StaffLoginDTO;
import com.ktv.common.auth.JwtUtil;
import com.ktv.user.auth.vo.LoginVO;
import com.ktv.user.staff.entity.StaffAccountDO;
import com.ktv.user.staff.mapper.StaffAccountMapper;
import com.ktv.user.staff.service.StaffLoginService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class StaffLoginServiceImpl extends ServiceImpl<StaffAccountMapper, StaffAccountDO> implements StaffLoginService {

    /** 账号不存在时的假哈希（cost 10）：也跑一次 BCrypt 比对，抹平耗时差异，防手机号枚举。 */
    private static final String DUMMY_HASH = "$2a$10$9Jbtn3sBwmlIyDuXSA30i.Zwlha1sZUomkrrSybBTqtJcFiyEjb7q";

    private final JwtUtil jwtUtil;
    private final StaffAccountMapper staffAccountMapper;
    private final BCryptPasswordEncoder passwordEncoder;

    @Override
    public LoginVO login(StaffLoginDTO dto) {
        //1、查账号
        StaffAccountDO staff = staffAccountMapper
                .selectOne(new LambdaQueryWrapper<StaffAccountDO>()
                        .eq(dto.getPhone() != null, StaffAccountDO::getPhone, dto.getPhone()));

        //2、账号不存在：也做一次 BCrypt 比对再抛，避免响应时长暴露手机号是否注册
        if (staff == null) {
            passwordEncoder.matches(dto.getPassword(), DUMMY_HASH);
            throw new BizException(ResultCode.BAD_CREDENTIALS);
        }
        //3、密码错误
        if (!passwordEncoder.matches(dto.getPassword(), staff.getPassword())) {
            throw new BizException(ResultCode.BAD_CREDENTIALS);
        }

        //4、状态检查（放验密之后）
        if (!LoginConstant.ACCOUNT_ACTIVE.equals(staff.getStatus())) {
            throw new BizException(ResultCode.FORBIDDEN, "账号已被禁用");  // BizException 支持自定义文案
        }

        // 5. 签发
        String token = jwtUtil.generate(staff.getId(), String.valueOf(AccountType.STAFF), staff.getRole(), staff.getStoreId());

        return new LoginVO(token, String.valueOf(AccountType.STAFF), staff.getRole(), staff.getStoreId());
    }
}
