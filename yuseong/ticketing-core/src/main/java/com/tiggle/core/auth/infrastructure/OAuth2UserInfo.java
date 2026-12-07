package com.tiggle.core.auth.infrastructure;

import com.tiggle.core.auth.domain.SocialProvider;

/** 소셜 로그인 제공자별 사용자 응답에서 공통 회원 속성을 추출하는 계약입니다. */
public interface OAuth2UserInfo {

    SocialProvider getProvider();

    String getProviderId();

    String getEmail();

    String getName();
}
