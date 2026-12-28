package com.ktv.gateway.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** 网关鉴权白名单（AntPath 风格）；由 application.yaml 的 ktv.auth.exclude-paths 注入。 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "ktv.auth")
public class AuthProperties {

    private List<String> excludePaths = new ArrayList<>();
}