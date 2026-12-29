package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.UpdateEventCommand;
import com.tiggle.core.organizer.domain.EventCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 행사 부분 수정 요청 본문을 표현하는 DTO입니다. */
@Schema(description = "행사 부분 수정 요청 (전달된 필드만 갱신하며 미입력 필드는 기존 값을 유지합니다)")
public record UpdateEventRequest(
        @Schema(description = "행사 제목 (선택, 미입력 시 기존 값 유지)", example = "2026 티글 뮤직 페스티벌")
        @Pattern(regexp = "(?s).*\\S.*", message = "행사 제목은 공백일 수 없습니다.")
        @Size(max = 200, message = "행사 제목은 200자를 초과할 수 없습니다.")
        String title,

        @Schema(description = "행사 상세 설명 (선택, 미입력 시 기존 값 유지)", example = "연말 대표 라이브 콘서트입니다.")
        @Pattern(regexp = "(?s).*\\S.*", message = "행사 설명은 공백일 수 없습니다.")
        String description,

        @Schema(description = "공연 장소 (선택, 미입력 시 기존 값 유지)", example = "올림픽공원 KSPO DOME")
        @Pattern(regexp = "(?s).*\\S.*", message = "행사 장소는 공백일 수 없습니다.")
        @Size(max = 200, message = "행사 장소는 200자를 초과할 수 없습니다.")
        String venue,

        @Schema(description = "행사 카테고리 (선택, 미입력 시 기존 값 유지)", example = "CONCERT")
        EventCategory category) {

    public UpdateEventCommand toCommand(Long organizerId, Long eventId) {
        return UpdateEventCommand.builder()
                .organizerId(organizerId)
                .eventId(eventId)
                .title(title)
                .description(description)
                .venue(venue)
                .category(category)
                .build();
    }
}
