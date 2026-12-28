package com.ktv.common.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** JwtUtil 纯单元测试：不起 Spring、不连库。 */
class JwtUtilTest {

    private static final String SECRET = "ktv-test-secret-0123456789abcdef";

    private final JwtUtil jwtUtil = new JwtUtil(new JwtProperties(SECRET, 120));

    @Test
    void staffTokenRoundTrip() {
        String token = jwtUtil.generate(1L, "STAFF", 1, null);
        Claims claims = jwtUtil.parse(token);

        assertEquals("1", claims.getSubject());
        assertEquals("STAFF", claims.get("accountType", String.class));
        assertEquals(1, claims.get("role", Integer.class));
        assertNull(claims.get("storeId"));
        assertEquals(36, claims.getId().length());
    }

    @Test
    void customerTokenWithoutStaffClaims() {
        String token = jwtUtil.generate(42L, "CUSTOMER", null, null);
        Claims claims = jwtUtil.parse(token);

        assertEquals("42", claims.getSubject());
        assertEquals("CUSTOMER", claims.get("accountType", String.class));
        assertNull(claims.get("role"));
        assertNull(claims.get("storeId"));
    }

    @Test
    void expiredTokenThrows() {
        JwtUtil expiredUtil = new JwtUtil(new JwtProperties(SECRET, -1));
        String token = expiredUtil.generate(1L, "STAFF", 1, null);

        assertThrows(ExpiredJwtException.class, () -> jwtUtil.parse(token));
    }
}
