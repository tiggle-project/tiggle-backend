package com.tiggle.core.auth.application;

import com.tiggle.core.auth.domain.SocialProvider;
import lombok.Builder;

/** 소셜 로그인 제공자로부터 전달받은 회원 식별자와 프로필 정보를 담는 애플리케이션 값 객체입니다. */
@Builder
public record SocialMemberProfile(SocialProvider provider, String providerId, String email, String name) {}
