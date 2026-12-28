package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.PresignedImageUpload;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/** 발급된 행사 이미지 Presigned PUT URL 정보를 반환하는 응답 DTO입니다. */
@Schema(description = "행사 이미지 Presigned PUT URL 발급 응답")
public record PresignedImageUploadResponse(
        @Schema(description = "S3 직접 업로드용 Presigned PUT URL")
        String uploadUrl,

        @Schema(
                description = "업로드 후 완료 등록 API에 전달할 S3 객체 키",
                example = "events/10/550e8400-e29b-41d4-a716-446655440000.png")
        String objectKey,

        @Schema(description = "Presigned URL 만료 시각 (UTC)", example = "2026-12-21T10:05:00Z")
        Instant expiresAt,

        @Schema(description = "클라이언트가 S3 PUT 업로드 시 반드시 포함해야 하는 헤더")
        Map<String, String> requiredHeaders) {

    public PresignedImageUploadResponse {
        requiredHeaders = requiredHeaders == null ? Map.of() : Map.copyOf(requiredHeaders);
    }

    public static PresignedImageUploadResponse from(PresignedImageUpload upload) {
        Objects.requireNonNull(upload, "upload must not be null");
        return new PresignedImageUploadResponse(
                upload.uploadUrl(), upload.objectKey(), upload.expiresAt(), upload.requiredHeaders());
    }
}
