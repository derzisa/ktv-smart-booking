package com.ktv.user.customer.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ktv.common.constant.LoginConstant;
import com.ktv.common.enums.AccountType;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.user.auth.dto.LoginDTO;
import com.ktv.user.auth.dto.RegisterDTO;
import com.ktv.common.auth.JwtUtil;
import com.ktv.user.auth.vo.LoginVO;
import com.ktv.user.customer.entity.CustomerAccountDO;
import com.ktv.user.customer.mapper.CustomerAccountMapper;
import com.ktv.user.customer.service.CustomerService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomerServiceImpl implements CustomerService {

    /** 账号不存在时的假哈希（cost 10）：也跑一次 BCrypt 比对，抹平耗时差异，防手机号枚举。 */
    private static final String DUMMY_HASH = "$2a$10$9Jbtn3sBwmlIyDuXSA30i.Zwlha1sZUomkrrSybBTqtJcFiyEjb7q";

    private final CustomerAccountMapper customerAccountMapper;
    private final BCryptPasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    @Override
    public void register(RegisterDTO dto) {
        //1、先查询账号是否存在
        CustomerAccountDO account = customerAccountMapper.selectOne(new LambdaQueryWrapper<CustomerAccountDO>()
                .eq(CustomerAccountDO::getPhone, dto.getPhone()));

        //2、如果存在
        if (account != null) {
            throw new BizException(ResultCode.DUPLICATE);
        }

        //3、不存在就新增
        account = new CustomerAccountDO();
        account.setPhone(dto.getPhone());
        account.setPassword(passwordEncoder.encode(dto.getPassword()));
        account.setNickname(dto.getNickname());
        try {
            customerAccountMapper.insert(account);
        } catch (DuplicateKeyException e) {
            throw new BizException(ResultCode.DUPLICATE);
        }

    }

    @Override
    public LoginVO login(LoginDTO dto) {
        //1、查账号
        CustomerAccountDO customer = customerAccountMapper
                .selectOne(new LambdaQueryWrapper<CustomerAccountDO>()
                        .eq(dto.getPhone() != null, CustomerAccountDO::getPhone, dto.getPhone()));

        //2、账号不存在：也做一次 BCrypt 比对再抛，避免响应时长暴露手机号是否注册
        if (customer == null) {
            passwordEncoder.matches(dto.getPassword(), DUMMY_HASH);
            throw new BizException(ResultCode.BAD_CREDENTIALS);
        }
        //3、密码错误
        if (!passwordEncoder.matches(dto.getPassword(), customer.getPassword())) {
            throw new BizException(ResultCode.BAD_CREDENTIALS);
        }

        //4、状态检查（放验密之后）
        if (!LoginConstant.ACCOUNT_ACTIVE.equals(customer.getStatus())) {
            throw new BizException(ResultCode.FORBIDDEN, "账号已被禁用");  // BizException 支持自定义文案
        }

        // 5. 签发
        String token = jwtUtil.generate(customer.getId(), String.valueOf(AccountType.CUSTOMER), null, null);

        return new LoginVO(token, String.valueOf(AccountType.CUSTOMER), null, null);
    }
}
