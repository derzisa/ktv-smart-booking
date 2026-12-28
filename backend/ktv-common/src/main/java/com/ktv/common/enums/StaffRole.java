package com.ktv.common.enums;

/**
 * 员工角色（对应 staff_account.role）：1=总部，2=门店。
 * <p>判定方法对 null 安全（null 返回 false），用于替代散落的 Objects.equals(role, 常量)。
 */
public enum StaffRole {

    HEADQUARTER(1),
    STORE(2);

    private final int code;

    StaffRole(int code) {
        this.code = code;
    }

    public int code() {
        return code;
    }

    /** 是否总部账号；role 为 null 时返回 false。 */
    public static boolean isHeadquarter(Integer role) {
        return role != null && role == HEADQUARTER.code;
    }

    /** 是否门店账号；role 为 null 时返回 false。 */
    public static boolean isStore(Integer role) {
        return role != null && role == STORE.code;
    }
}
