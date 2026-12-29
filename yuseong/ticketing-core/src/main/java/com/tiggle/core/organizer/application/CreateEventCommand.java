package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.EventCategory;
import lombok.Builder;

/** 행사 등록에 필요한 입력 값을 전달하는 애플리케이션 명령 객체입니다. */
@Builder
public record CreateEventCommand(
        Long organizerId, String title, String description, String venue, EventCategory category) {}
