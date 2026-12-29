package com.tiggle.core.auth.domain;

import java.util.Locale;

public enum SocialProvider {
    GOOGLE;

    // 1. OAuth2 등록 ID(google)를 제공자 값으로 변환
    public static SocialProvider fromRegistrationId(String registrationId) {
        return valueOf(registrationId.toUpperCase(Locale.ROOT));
    }
}
