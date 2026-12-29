package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.SocialProvider;

/** 제공자 응답을 우리 형태로 바꾼 값. 서비스는 Spring Security 타입을 모른다. */
public record SocialProfile(SocialProvider provider, String providerId, String email, String name) {}
