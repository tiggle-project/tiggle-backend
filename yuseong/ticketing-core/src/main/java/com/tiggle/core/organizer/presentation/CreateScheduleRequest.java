package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.CreateScheduleCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

/** 회차 등록 요청 본문 DTO입니다. */
@Schema(description = "회차 등록 요청")
public record CreateScheduleRequest(
        @Schema(description = "공연 일시 (UTC ISO-8601)", example = "2027-01-15T10:00:00Z")
        @NotNull(message = "공연 일시는 필수입니다.")
        Instant performanceAt,

        @Schema(description = "예매 오픈 시각 (UTC ISO-8601)", example = "2027-01-01T10:00:00Z")
        @NotNull(message = "예매 오픈 시각은 필수입니다.")
        Instant salesOpenAt,

        @Schema(description = "예매 마감 시각 (UTC ISO-8601)", example = "2027-01-15T09:00:00Z")
        @NotNull(message = "예매 마감 시각은 필수입니다.")
        Instant salesCloseAt) {

    public CreateScheduleCommand toCommand(Long organizerId, Long eventId) {
        return CreateScheduleCommand.builder()
                .organizerId(organizerId)
                .eventId(eventId)
                .performanceAt(performanceAt)
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .build();
    }
}
