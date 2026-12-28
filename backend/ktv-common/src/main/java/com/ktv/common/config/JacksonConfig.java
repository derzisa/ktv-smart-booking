package com.ktv.common.config;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.StdSerializer;
import tools.jackson.databind.ser.std.ToStringSerializer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Jackson 全局配置（Boot4 = Jackson3，包名 tools.jackson.*），以 AutoConfiguration 注册，
 * 任何引 ktv-common 的 Boot 服务自动生效。
 *
 * 约定：
 * - Long/long → 字符串（JS Number 仅 53 位安全整数，19 位雪花 ID 收裸数字会精度丢失）；
 * - LocalDateTime → ISO-8601 带 +08:00（如 2026-11-19T19:00:00+08:00），反序列化兼容带/不带偏移量；
 * - LocalDate → yyyy-MM-dd；LocalTime → HH:mm:ss（秒固定输出，精度到分钟由业务保证）。
 */
@AutoConfiguration
public class JacksonConfig {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    @Bean
    public SimpleModule ktvJacksonModule() {
        SimpleModule module = new SimpleModule("ktv-common");
        // 只把装箱 Long（ID 字段）序列化成字符串；原始 long（如分页 total/page/size）保持数字
        module.addSerializer(Long.class, ToStringSerializer.instance);
        module.addSerializer(LocalDate.class, ToStringSerializer.instance);
        module.addSerializer(LocalTime.class, new LocalTimeSerializer());
        module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer());
        module.addDeserializer(LocalDateTime.class, new LocalDateTimeDeserializer());
        return module;
    }

    static final class LocalTimeSerializer extends StdSerializer<LocalTime> {

        LocalTimeSerializer() {
            super(LocalTime.class);
        }

        @Override
        public void serialize(LocalTime value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            gen.writeString(value.format(TIME));
        }
    }

    static final class LocalDateTimeSerializer extends StdSerializer<LocalDateTime> {

        LocalDateTimeSerializer() {
            super(LocalDateTime.class);
        }

        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            gen.writeString(value.atZone(ZONE).format(DATE_TIME));
        }
    }

    static final class LocalDateTimeDeserializer extends StdDeserializer<LocalDateTime> {

        LocalDateTimeDeserializer() {
            super(LocalDateTime.class);
        }

        @Override
        public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
            String text = p.getString().trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return OffsetDateTime.parse(text).atZoneSameInstant(ZONE).toLocalDateTime();
            } catch (DateTimeParseException e) {
                return LocalDateTime.parse(text);
            }
        }
    }
}