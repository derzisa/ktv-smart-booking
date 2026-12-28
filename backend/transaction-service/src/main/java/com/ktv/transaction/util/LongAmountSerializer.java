package com.ktv.transaction.util;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

/** 金额字段用数字输出；common 的全局 Long→String 只服务于 ID，金额按 openapi 必须是整数。 */
public class LongAmountSerializer extends StdSerializer<Long> {

    public LongAmountSerializer() {
        super(Long.class);
    }

    @Override
    public void serialize(Long value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
        gen.writeNumber(value);
    }
}