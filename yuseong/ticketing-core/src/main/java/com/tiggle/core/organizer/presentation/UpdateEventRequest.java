package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.UpdateEventCommand;
import com.tiggle.core.organizer.domain.EventCategory;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 행사 부분 수정 요청 본문을 표현하는 DTO입니다. */
public record UpdateEventRequest(
        @Pattern(regexp = "(?s).*\\S.*", message = "행사 제목은 공백일 수 없습니다.")
        @Size(max = 200, message = "행사 제목은 200자를 초과할 수 없습니다.")
        String title,

        @Pattern(regexp = "(?s).*\\S.*", message = "행사 설명은 공백일 수 없습니다.")
        String description,

        @Pattern(regexp = "(?s).*\\S.*", message = "행사 장소는 공백일 수 없습니다.")
        @Size(max = 200, message = "행사 장소는 200자를 초과할 수 없습니다.")
        String venue,

        EventCategory category) {

    public UpdateEventCommand toCommand() {
        return new UpdateEventCommand(title, description, venue, category);
    }
}
