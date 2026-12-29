package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.CreateEventCommand;
import com.tiggle.core.organizer.domain.EventCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 행사 등록 요청 본문을 표현하는 DTO입니다. */
@Schema(description = "행사 등록 요청")
public record CreateEventRequest(
        @Schema(description = "행사 제목", example = "2026 티글 뮤직 페스티벌")
        @NotBlank(message = "행사 제목은 필수입니다.")
        @Size(max = 200, message = "행사 제목은 200자를 초과할 수 없습니다.")
        String title,

        @Schema(description = "행사 상세 설명", example = "연말 대표 라이브 콘서트입니다.") @NotBlank(message = "행사 설명은 필수입니다.")
        String description,

        @Schema(description = "공연 장소", example = "올림픽공원 KSPO DOME")
        @NotBlank(message = "행사 장소는 필수입니다.")
        @Size(max = 200, message = "행사 장소는 200자를 초과할 수 없습니다.")
        String venue,

        @Schema(description = "행사 카테고리", example = "CONCERT") @NotNull(message = "행사 카테고리는 필수입니다.")
        EventCategory category) {

    public CreateEventCommand toCommand(Long organizerId) {
        return CreateEventCommand.builder()
                .organizerId(organizerId)
                .title(title)
                .description(description)
                .venue(venue)
                .category(category)
                .build();
    }
}
