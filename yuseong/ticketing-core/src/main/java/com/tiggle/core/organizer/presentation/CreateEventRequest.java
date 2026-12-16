package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.CreateEventCommand;
import com.tiggle.core.organizer.domain.EventCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 행사 등록 요청 본문을 표현하는 DTO입니다. */
public record CreateEventRequest(
        @NotBlank(message = "행사 제목은 필수입니다.") @Size(max = 200, message = "행사 제목은 200자를 초과할 수 없습니다.")
        String title,

        @NotBlank(message = "행사 설명은 필수입니다.") String description,

        @NotBlank(message = "행사 장소는 필수입니다.") @Size(max = 200, message = "행사 장소는 200자를 초과할 수 없습니다.")
        String venue,

        @NotNull(message = "행사 카테고리는 필수입니다.") EventCategory category) {

    public CreateEventCommand toCommand() {
        return new CreateEventCommand(title, description, venue, category);
    }
}
