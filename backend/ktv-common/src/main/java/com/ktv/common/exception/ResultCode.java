package com.ktv.common.exception;

import lombok.Getter;

/**
 * 统一返回码表（含成功码）。
 * 每项绑定 code + 默认 message；业务代码禁止手写数字码（见 AGENTS §2.4）。
 * 只增不改：已发布的码不得改含义。
 */
@Getter
public enum ResultCode {

    SUCCESS(0, "OK"),

    PARAM_ERROR(40001, "参数校验失败"),

    UNAUTHORIZED(40101, "未登录或 token 无效"),
    TOKEN_EXPIRED(40102, "token 已过期"),

    BAD_CREDENTIALS(40103, "手机号或密码错误"),   // 放在 UNAUTHORIZED 附近
    DUPLICATE(40904, "资源已存在"),               // 放在 DUPLICATE_SUBMIT 附近

    FORBIDDEN(40301, "无权限"),
    DATA_SCOPE_DENIED(40302, "越权访问"),

    NOT_FOUND(40401, "资源不存在"),

    BOOKING_TIME_CONFLICT(40901, "预约时间区间冲突"),
    STATUS_NOT_ALLOWED(40902, "当前状态不允许该操作"),
    DUPLICATE_SUBMIT(40903, "重复提交"),
    STORE_NOT_OPEN(40905, "门店未营业"),
    BOOKING_START_IN_PAST(40906, "开始时间不能早于当前时间"),

    // AI 智能预约助手限流（HTTP 429）：默认每顾客每分钟 10 次
    RATE_LIMITED(42901, "请求频率超限"),

    SYSTEM_ERROR(50001, "系统内部错误"),
    // AI 智能预约助手不可用（HTTP 503）：AI 开关关闭 / 未配置 key / 模型异常或超时
    AI_UNAVAILABLE(50301, "AI 服务暂不可用");

    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    /** 按业务码反查枚举；未知码返回 SYSTEM_ERROR。供 Feign ErrorDecoder 保留下游业务码。 */
    public static ResultCode fromCode(int code) {
        for (ResultCode value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return SYSTEM_ERROR;
    }
}