package com.ktv.user.staff.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.ktv.user.auth.dto.LoginDTO;
import com.ktv.user.auth.dto.StaffLoginDTO;
import com.ktv.user.auth.vo.LoginVO;
import com.ktv.user.staff.entity.StaffAccountDO;

public interface StaffLoginService extends IService<StaffAccountDO> {

    LoginVO login(StaffLoginDTO dto);
}
