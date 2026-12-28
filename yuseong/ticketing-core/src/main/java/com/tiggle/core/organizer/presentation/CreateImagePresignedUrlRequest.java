package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.CreateImagePresignedUrlCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 행사 이미지 Presigned PUT URL 발급 요청 본문 DTO입니다. */
@Schema(description = "행사 이미지 Presigned PUT URL 발급 요청")
public record CreateImagePresignedUrlRequest(
        @Schema(description = "이미지 MIME 타입 (image/jpeg, image/png, image/webp)", example = "image/png")
        @NotBlank(message = "이미지 Content-Type은 필수입니다.")
        String contentType,

        @Schema(description = "이미지 파일 크기 (바이트, 1 이상 5242880 이하)", example = "1048576")
        @NotNull(message = "이미지 파일 크기는 필수입니다.")
        Long fileSize) {

    public CreateImagePresignedUrlCommand toCommand(Long organizerId, Long eventId) {
        return CreateImagePresignedUrlCommand.builder()
                .organizerId(organizerId)
                .eventId(eventId)
                .contentType(contentType)
                .fileSize(fileSize)
                .build();
    }
}
