package com.ktv.ai.model.record.tool;

/** AI 只读工具结构化错误：code 复用 ResultCode，不新增错误码；不冒泡异常到对话链路。 */
public record AiToolError(int code, String message) {
}
