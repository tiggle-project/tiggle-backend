package com.tiggle.core.auth.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 인증 쿠키의 보안 속성을 바인딩하는 설정 레코드입니다. */
@ConfigurationProperties(prefix = "tiggle.auth.cookie")
public record AuthCookieProperties(boolean secure) {}
