package com.ktv.common.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ktv.jwt")
public record JwtProperties(String secret, long expireMinutes) {
}