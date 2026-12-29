package com.tiggle.core.auth.application;

public record TokenPair(
        String accessToken, long accessTokenExpiresIn, String refreshToken, long refreshTokenExpiresIn) {}
