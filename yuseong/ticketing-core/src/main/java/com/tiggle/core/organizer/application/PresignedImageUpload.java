package com.tiggle.core.organizer.application;

import java.time.Instant;
import java.util.Map;

/** 발급된 행사 이미지 Presigned PUT URL과 객체 키, 만료 시각, 필수 업로드 헤더입니다. */
public record PresignedImageUpload(
        String uploadUrl, String objectKey, Instant expiresAt, Map<String, String> requiredHeaders) {

    public PresignedImageUpload {
        requiredHeaders = requiredHeaders == null ? Map.of() : Map.copyOf(requiredHeaders);
    }
}
