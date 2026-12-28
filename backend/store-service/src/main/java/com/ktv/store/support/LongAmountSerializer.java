package com.ktv.store.support;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * 金额字段专用序列化器：覆盖 ktv-common 的全局 Long→String。
 * 依据：Long 转字符串是为 ID 防 JS 精度丢失；金额必须是数字（整数分）。
 */
public class LongAmountSerializer extends StdSerializer<Long> {

    public LongAmountSerializer() {
        super(Long.class);
    }

    @Override
    public void serialize(Long value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
        gen.writeNumber(value);
    }
}