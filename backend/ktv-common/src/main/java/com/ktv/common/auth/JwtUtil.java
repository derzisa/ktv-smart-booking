package com.ktv.common.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

/** JWT 签发/解析。 */
public class JwtUtil {

    private final SecretKey key;
    private final long expireMinutes;

    public JwtUtil(JwtProperties props) {
        this.expireMinutes = props.expireMinutes();
        byte[] secretBytes = props.secret() == null ? new byte[0] : props.secret().getBytes(StandardCharsets.UTF_8);
        // HS256 要求密钥 >= 32 字节；显式校验，给出比 jjwt WeakKeyException 更明确的启动错误
        if (secretBytes.length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET 长度不足 32 字节（当前 " + secretBytes.length + " 字节），请通过环境变量注入更长密钥");
        }
        this.key = Keys.hmacShaKeyFor(secretBytes);
    }

    public String generate(Long accountId, String accountType, Integer role, Long storeId) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(accountId))
                .claim("accountType", accountType)
                .claim("role", role)
                .claim("storeId", storeId)
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expireMinutes * 60 * 1000))
                .signWith(key)
                .compact();
    }

    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}