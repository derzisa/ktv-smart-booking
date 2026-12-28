package com.ktv.common.config;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JacksonConfigTest {

    private final JsonMapper mapper = JsonMapper.builder()
            .addModule(new JacksonConfig().ktvJacksonModule())
            .build();

    @Test
    void longSerializedAsString() {
        assertEquals("\"1948372615948372615\"", mapper.writeValueAsString(1948372615948372615L));
    }

    @Test
    void localDateTimeSerializedWithShanghaiOffset() {
        assertEquals("\"2026-11-19T19:00:00+08:00\"",
                mapper.writeValueAsString(LocalDateTime.of(2026, 11, 19, 19, 0)));
    }

    @Test
    void localDateTimeDeserializedFromOffsetText() {
        assertEquals(LocalDateTime.of(2026, 11, 19, 19, 0),
                mapper.readValue("\"2026-11-19T19:00:00+08:00\"", LocalDateTime.class));
    }

    @Test
    void localDateTimeDeserializedFromPlainText() {
        assertEquals(LocalDateTime.of(2026, 11, 19, 19, 0),
                mapper.readValue("\"2026-11-19T19:00:00\"", LocalDateTime.class));
    }

    @Test
    void localDateAndTimeUseIsoText() {
        assertEquals("\"2026-11-19\"", mapper.writeValueAsString(LocalDate.of(2026, 11, 19)));
        assertEquals("\"19:00:00\"", mapper.writeValueAsString(LocalTime.of(19, 0)));
    }
}