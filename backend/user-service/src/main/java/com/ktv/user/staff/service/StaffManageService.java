package com.ktv.user.staff.service;

import com.ktv.common.result.PageResult;
import com.ktv.user.staff.dto.StaffQueryDTO;
import com.ktv.user.staff.dto.StaffSaveDTO;
import com.ktv.user.staff.dto.StaffUpdateDTO;
import com.ktv.user.staff.vo.StaffVO;

/**
 * 员工账号管理（仅总部 role=1 可用；门店账号只能读自己，不能管理）。
 * 业务规则见 docs/api/draft-user-management.md。
 */
public interface StaffManageService {

    /** 创建员工：phone 唯一（重复 40904），role=2 必须带 storeId。 */
    Long create(StaffSaveDTO dto);

    PageResult<StaffVO> page(StaffQueryDTO query);

    StaffVO detail(Long id);

    /** 局部更新；role 不可改；禁用走 status=DISABLED。 */
    void update(Long id, StaffUpdateDTO dto);
}
