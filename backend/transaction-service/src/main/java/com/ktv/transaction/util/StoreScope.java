package com.ktv.transaction.util;

import com.ktv.common.auth.UserContext;
import com.ktv.common.enums.AccountType;
import com.ktv.common.enums.StaffRole;
import com.ktv.common.exception.BizException;
import com.ktv.common.exception.ResultCode;

import java.util.Objects;

/**
 * 谁能看哪家店。
 * 管理端查预约、查订单、查开门记录，都要按同一条规则限制：总部看全部，门店只看自己这家。
 * 规则只写在这里一份，三个地方都来调，免得改了一处、漏了两处。
 */
public final class StoreScope {

    // 工具类，不需要创建对象
    private StoreScope() {
    }

    /**
     * 确认调用的人是员工。是就原样返回，不是就抛错。
     * 没登录抛 40101；登录了但不是员工（比如顾客账号）抛 40301。
     */
    public static UserContext.LoginUser checkStaff(UserContext.LoginUser caller) {
        if (caller == null || caller.id() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        if (!AccountType.STAFF.getType().equals(caller.accountType())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        return caller;
    }

    /**
     * 算出这次允许查哪家店。
     * 返回一个门店 ID。总部账号不指定门店时返回 null，表示"所有门店都行"。
     *
     * 规则：
     *   总部账号（role=1）：想查哪家查哪家，原样返回传进来的门店 ID
     *   门店账号（role=2）：只能查自己这家
     * 抛错：没登录 40101；不是员工或角色认不出来 40301；门店账号想查别家店 40302。
     */
    public static Long allowedStoreId(UserContext.LoginUser caller, Long requestedStoreId) {
        // 先确认是员工
        checkStaff(caller);
        // 总部：不限门店
        if (StaffRole.isHeadquarter(caller.role())) {
            return requestedStoreId;
        }
        // 既不是总部也不是门店账号：角色认不出来，拒绝
        if (!StaffRole.isStore(caller.role())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        // 门店账号但没绑定门店：数据不对，拒绝
        if (caller.storeId() == null) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        // 门店账号指定了别家店：越权
        if (requestedStoreId != null && !Objects.equals(requestedStoreId, caller.storeId())) {
            throw new BizException(ResultCode.DATA_SCOPE_DENIED);
        }
        // 没指定门店，或者指定的就是自己店：都查自己店
        return caller.storeId();
    }
}
