package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.RegisterEventImageCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** S3 업로드 완료 후 행사 이미지 등록 요청 본문 DTO입니다. */
@Schema(description = "행사 이미지 완료 등록 요청")
public record RegisterEventImageRequest(
        @Schema(
                description = "Presigned URL 발급 시 받은 S3 객체 키",
                example = "events/10/550e8400-e29b-41d4-a716-446655440000.png")
        @NotBlank(message = "이미지 객체 키는 필수입니다.")
        String objectKey) {

    public RegisterEventImageCommand toCommand(Long organizerId, Long eventId) {
        return RegisterEventImageCommand.builder()
                .organizerId(organizerId)
                .eventId(eventId)
                .objectKey(objectKey)
                .build();
    }
}
