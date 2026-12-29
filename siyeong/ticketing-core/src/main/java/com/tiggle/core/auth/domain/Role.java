package com.tiggle.core.auth.domain;

public enum Role {
    BUYER,
    ORGANIZER,
    ADMIN;

    // 1. Spring Security 권한 이름(ROLE_ 접두사)으로 변환
    public String authority() {
        return "ROLE_" + name();
    }
}
