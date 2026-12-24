package com.tiggle.core.organizer.application;

import java.time.Instant;
import java.util.Map;

/** S3 Presigned PUT 업로드 URL, 만료 시각 및 클라이언트가 전송해야 하는 필수 헤더입니다. */
public record PresignedPutUrl(String uploadUrl, Instant expiresAt, Map<String, String> requiredHeaders) {

    public PresignedPutUrl {
        requiredHeaders = requiredHeaders == null ? Map.of() : Map.copyOf(requiredHeaders);
    }
}
