package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.RegisteredEventImage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;

/** 완료 등록된 행사 이미지 정보를 반환하는 응답 DTO입니다. */
@Builder
@Schema(description = "행사 이미지 등록 응답")
public record EventImageResponse(
        @Schema(description = "이미지 식별자", example = "1") Long id,
        @Schema(description = "행사 식별자", example = "10") Long eventId,

        @Schema(description = "S3 객체 키", example = "events/10/550e8400-e29b-41d4-a716-446655440000.png")
        String objectKey,

        @Schema(
                description = "외부 공개 이미지 URL",
                example = "http://localhost:4566/tiggle-events/events/10/550e8400-e29b-41d4-a716-446655440000.png")
        String url,

        @Schema(description = "S3 HeadObject로 검증된 실제 MIME 타입", example = "image/png")
        String contentType,

        @Schema(description = "S3 HeadObject로 검증된 실제 파일 크기 (바이트)", example = "1048576")
        Long fileSize,

        @Schema(description = "등록 시각 (UTC)") Instant createdAt) {

    public static EventImageResponse from(RegisteredEventImage image) {
        Objects.requireNonNull(image, "image must not be null");
        return EventImageResponse.builder()
                .id(image.id())
                .eventId(image.eventId())
                .objectKey(image.objectKey())
                .url(image.url())
                .contentType(image.contentType())
                .fileSize(image.fileSize())
                .createdAt(image.createdAt())
                .build();
    }
}
