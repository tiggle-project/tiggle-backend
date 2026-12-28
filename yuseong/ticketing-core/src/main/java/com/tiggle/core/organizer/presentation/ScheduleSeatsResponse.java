package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.ScheduleSeats;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import com.tiggle.core.organizer.domain.SeatStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;

/** 회차 좌석 조회 응답 DTO입니다. */
@Builder
@Schema(description = "회차 좌석 조회 응답")
public record ScheduleSeatsResponse(
        @Schema(description = "회차 식별자", example = "10") Long scheduleId,
        @Schema(description = "행사 식별자", example = "1") Long eventId,

        @Schema(description = "공연 일시 (UTC)", example = "2027-01-15T10:00:00Z")
        Instant performanceAt,

        @Schema(description = "예매 오픈 시각 (UTC)", example = "2027-01-01T01:00:00Z")
        Instant salesOpenAt,

        @Schema(description = "예매 마감 시각 (UTC)", example = "2027-01-15T09:00:00Z")
        Instant salesCloseAt,

        @Schema(description = "서버 시각 기준 회차 유효 상태", example = "OPEN")
        ScheduleStatus status,

        @Schema(description = "등급별 가격과 총 좌석 수 및 잔여 좌석 수 목록 (id 오름차순)")
        List<SeatGradeResponse> grades,

        @Schema(description = "좌표 사전순(section, rowLabel, seatNumber 오름차순) 좌석 목록")
        List<SeatResponse> seats) {

    public ScheduleSeatsResponse {
        grades = grades == null ? List.of() : List.copyOf(grades);
        seats = seats == null ? List.of() : List.copyOf(seats);
    }

    public static ScheduleSeatsResponse from(ScheduleSeats scheduleSeats) {
        Objects.requireNonNull(scheduleSeats, "scheduleSeats must not be null");
        List<SeatGradeResponse> gradeResponses =
                scheduleSeats.grades().stream().map(SeatGradeResponse::from).toList();
        List<SeatResponse> seatResponses =
                scheduleSeats.seats().stream().map(SeatResponse::from).toList();
        return ScheduleSeatsResponse.builder()
                .scheduleId(scheduleSeats.scheduleId())
                .eventId(scheduleSeats.eventId())
                .performanceAt(scheduleSeats.performanceAt())
                .salesOpenAt(scheduleSeats.salesOpenAt())
                .salesCloseAt(scheduleSeats.salesCloseAt())
                .status(scheduleSeats.status())
                .grades(gradeResponses)
                .seats(seatResponses)
                .build();
    }

    /** 회차 내 좌석 등급별 가격과 잔여석 요약 응답 항목입니다. */
    @Builder
    @Schema(description = "좌석 등급별 가격과 잔여석 요약")
    public record SeatGradeResponse(
            @Schema(description = "좌석 등급 식별자", example = "100")
            Long id,

            @Schema(description = "등급 이름", example = "VIP") String name,

            @Schema(description = "등급 가격 (원)", example = "150000")
            Integer price,

            @Schema(description = "등급 총 좌석 수", example = "40")
            long totalSeatCount,

            @Schema(description = "예매 가능(AVAILABLE) 잔여 좌석 수", example = "25")
            long availableSeatCount) {

        public static SeatGradeResponse from(ScheduleSeats.SeatGradeSummary summary) {
            Objects.requireNonNull(summary, "summary must not be null");
            return SeatGradeResponse.builder()
                    .id(summary.id())
                    .name(summary.name())
                    .price(summary.price())
                    .totalSeatCount(summary.totalSeatCount())
                    .availableSeatCount(summary.availableSeatCount())
                    .build();
        }
    }

    /** 회차 내 개별 좌석 정보 응답 항목입니다. */
    @Builder
    @Schema(description = "개별 좌석 좌표와 상태 정보")
    public record SeatResponse(
            @Schema(description = "좌석 식별자", example = "1001")
            Long id,

            @Schema(description = "좌석 등급 식별자 (grades[].id 참조)", example = "100")
            Long seatGradeId,

            @Schema(description = "구역", example = "A") String section,
            @Schema(description = "열", example = "1") String rowLabel,
            @Schema(description = "좌석 번호", example = "1") String seatNumber,

            @Schema(description = "좌석 상태", example = "AVAILABLE")
            SeatStatus status) {

        public static SeatResponse from(ScheduleSeats.SeatSummary summary) {
            Objects.requireNonNull(summary, "summary must not be null");
            return SeatResponse.builder()
                    .id(summary.id())
                    .seatGradeId(summary.seatGradeId())
                    .section(summary.section())
                    .rowLabel(summary.rowLabel())
                    .seatNumber(summary.seatNumber())
                    .status(summary.status())
                    .build();
        }
    }
}
