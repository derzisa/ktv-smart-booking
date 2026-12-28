package com.ktv.user.customer.service;

import com.ktv.user.auth.dto.LoginDTO;
import com.ktv.user.auth.dto.RegisterDTO;
import com.ktv.user.auth.vo.LoginVO;

/** 顾客注册与登录。 */
public interface CustomerService {

    /**
     * 顾客注册：手机号唯一（重复抛 BizException(DUPLICATE, 40904)），密码 BCrypt 存储。
     */
    void register(RegisterDTO dto);

    /**
     * 顾客登录：账号或密码错误统一 40103，禁用账号 40301；claims 只含 sub/accountType/jti/iat/exp。
     */
    LoginVO login(LoginDTO dto);
}
