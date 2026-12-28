package com.ktv.user.staff.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ktv.common.constant.LoginConstant;
import com.ktv.common.enums.AccountType;
import com.ktv.common.enums.StaffRole;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;
import com.ktv.common.result.PageResult;
import com.ktv.common.auth.UserContext;
import com.ktv.user.staff.dto.StaffQueryDTO;
import com.ktv.user.staff.dto.StaffSaveDTO;
import com.ktv.user.staff.dto.StaffUpdateDTO;
import com.ktv.user.staff.entity.StaffAccountDO;
import com.ktv.user.staff.mapper.StaffAccountMapper;
import com.ktv.user.staff.service.StaffManageService;
import com.ktv.user.staff.vo.StaffVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Objects;

/**
 * 员工管理业务规则（openapi v1.4.0）：
 * - 写操作（create/update）仅 STAFF + role=1；
 * - role=2 只能看本店（列表强制覆盖 storeId，按 id 越权返回 40302）；
 * - role=2 必须绑定 storeId，role=1 不得绑定；
 * - 禁止禁用最后一个启用中的总部账号（40902）。
 * 身份一律取自 UserContext。
 */
@Service
@RequiredArgsConstructor
public class StaffManageServiceImpl implements StaffManageService {

    private static final String STATUS_ACTIVE = LoginConstant.ACCOUNT_ACTIVE;
    private static final String STATUS_DISABLED = LoginConstant.ACCOUNT_DISABLED;

    private final StaffAccountMapper staffAccountMapper;
    private final BCryptPasswordEncoder passwordEncoder;

    @Override
    public Long create(StaffSaveDTO dto) {
        requireHeadquarter();
        checkRoleStorePair(dto.getRole(), dto.getStoreId());

        Long exists = staffAccountMapper.selectCount(new LambdaQueryWrapper<StaffAccountDO>()
                .eq(StaffAccountDO::getPhone, dto.getPhone()));
        if (exists != null && exists > 0) {
            throw new BizException(ResultCode.DUPLICATE);
        }

        StaffAccountDO staff = new StaffAccountDO();
        staff.setPhone(dto.getPhone());
        staff.setPassword(passwordEncoder.encode(dto.getPassword()));
        staff.setName(dto.getName());
        staff.setRole(dto.getRole());
        staff.setStoreId(dto.getStoreId());
        staff.setStatus(STATUS_ACTIVE);
        try {
            staffAccountMapper.insert(staff);
        } catch (DuplicateKeyException e) {
            // 并发创建同手机号：唯一索引兜底
            throw new BizException(ResultCode.DUPLICATE);
        }
        return staff.getId();
    }

    @Override
    public PageResult<StaffVO> page(StaffQueryDTO query) {
        UserContext.LoginUser caller = requireStaff();

        Page<StaffAccountDO> page = new Page<>(query.getPage(), query.getSize());
        LambdaQueryWrapper<StaffAccountDO> wrapper = new LambdaQueryWrapper<StaffAccountDO>()
                .eq(query.getRole() != null, StaffAccountDO::getRole, query.getRole())
                .eq(StringUtils.hasText(query.getStatus()), StaffAccountDO::getStatus, query.getStatus())
                .like(StringUtils.hasText(query.getPhone()), StaffAccountDO::getPhone, query.getPhone())
                .orderByDesc(StaffAccountDO::getCreatedAt);
        if (isStoreCaller(caller)) {
            // 门店账号：强制只看本店，忽略请求里的 storeId
            wrapper.eq(StaffAccountDO::getStoreId, caller.storeId());
        } else {
            wrapper.eq(query.getStoreId() != null, StaffAccountDO::getStoreId, query.getStoreId());
        }

        Page<StaffAccountDO> result = staffAccountMapper.selectPage(page, wrapper);
        List<StaffVO> vos = result.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(vos, result.getTotal(), query.getPage(), query.getSize());
    }

    @Override
    public StaffVO detail(Long id) {
        UserContext.LoginUser caller = requireStaff();
        StaffAccountDO staff = staffAccountMapper.selectById(id);
        if (staff == null) {
            throw new BizException(ResultCode.NOT_FOUND, "员工不存在");
        }
        if (isStoreCaller(caller) && !Objects.equals(staff.getStoreId(), caller.storeId())) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        return toVO(staff);
    }

    @Override
    public void update(Long id, StaffUpdateDTO dto) {
        requireHeadquarter();
        StaffAccountDO target = staffAccountMapper.selectById(id);
        if (target == null) {
            throw new BizException(ResultCode.NOT_FOUND, "员工不存在");
        }
        if (dto.getStoreId() != null && StaffRole.isHeadquarter(target.getRole())) {
            throw new BizException(ResultCode.PARAM_ERROR, "总部账号不能绑定门店");
        }
        boolean hasChanges = dto.getName() != null || dto.getStoreId() != null || dto.getStatus() != null;
        if (!hasChanges) {
            throw new BizException(ResultCode.PARAM_ERROR, "没有可更新的字段");
        }

        boolean disablingHeadquarter = StaffRole.isHeadquarter(target.getRole())
                && STATUS_DISABLED.equals(dto.getStatus())
                && !STATUS_DISABLED.equals(target.getStatus());
        if (disablingHeadquarter) {
            Long otherActiveHq = staffAccountMapper.selectCount(new LambdaQueryWrapper<StaffAccountDO>()
                    .eq(StaffAccountDO::getRole, StaffRole.HEADQUARTER.code())
                    .eq(StaffAccountDO::getStatus, STATUS_ACTIVE)
                    .ne(StaffAccountDO::getId, id));
            if (otherActiveHq == null || otherActiveHq == 0) {
                throw new BizException(ResultCode.STATUS_NOT_ALLOWED, "不能禁用最后一个启用中的总部账号");
            }
        }

        StaffAccountDO update = new StaffAccountDO();
        update.setId(id);
        update.setName(dto.getName());
        update.setStoreId(dto.getStoreId());
        update.setStatus(dto.getStatus());
        if (staffAccountMapper.updateById(update) <= 0) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "修改员工失败");
        }
    }

    private void checkRoleStorePair(Integer role, Long storeId) {
        if (StaffRole.isStore(role) && storeId == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "门店员工必须指定门店");
        }
        if (StaffRole.isHeadquarter(role) && storeId != null) {
            throw new BizException(ResultCode.PARAM_ERROR, "总部账号不能绑定门店");
        }
    }

    private StaffVO toVO(StaffAccountDO staff) {
        StaffVO vo = new StaffVO();
        BeanUtils.copyProperties(staff, vo);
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

    private void requireHeadquarter() {
        UserContext.LoginUser user = requireStaff();
        if (!StaffRole.isHeadquarter(user.role())) {
            throw new BizException(ResultCode.FORBIDDEN, "仅总部账号可执行该操作");
        }
    }

    private boolean isStoreCaller(UserContext.LoginUser caller) {
        return StaffRole.isStore(caller.role());
    }
}