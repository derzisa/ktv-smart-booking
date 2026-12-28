package com.ktv.common.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** JWT_SECRET 构造期校验：<32 字节必须抛 IllegalStateException 且文案明确。 */
class JwtUtilSecretValidationTest {

    @Test
    void shortSecretRejectedWithClearMessage() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new JwtUtil(new JwtProperties("too-short-secret", 120)));

        assertTrue(ex.getMessage().contains("JWT_SECRET 长度不足 32 字节"));
    }

    @Test
    void missingSecretRejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new JwtUtil(new JwtProperties(null, 120)));

        assertTrue(ex.getMessage().contains("JWT_SECRET 长度不足 32 字节"));
    }

    @Test
    void exactly32BytesAccepted() {
        assertDoesNotThrow(() -> new JwtUtil(new JwtProperties("0123456789abcdef0123456789abcdef", 120)));
    }
}