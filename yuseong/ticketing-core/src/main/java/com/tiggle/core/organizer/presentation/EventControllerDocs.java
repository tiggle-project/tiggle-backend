package com.tiggle.core.organizer.presentation;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;

/** 공개 행사 조회 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Event", description = "공개 행사 조회 API")
public interface EventControllerDocs {

    @Operation(
            summary = "공개 행사 목록 동적 검색",
            description = "인증 여부와 무관하게 카테고리, 기간(공연 일시 기준), 판매 상태를 조합해 행사 목록을 페이지네이션해 조회합니다.")
    @SecurityRequirements
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "행사 목록 조회 성공"),
        @ApiResponse(responseCode = "400", description = "잘못된 기간 범위(from > to), 허용되지 않은 정렬 필드 또는 페이지네이션 입력 오류")
    })
    PageResponse<EventSummaryResponse> searchEvents(
            @Parameter(description = "행사 카테고리 필터", example = "CONCERT") EventCategory category,
            @Parameter(description = "공연 일시 조회 시작 시각 (UTC ISO-8601, 포함)", example = "2026-12-01T00:00:00Z")
                    Instant from,
            @Parameter(description = "공연 일시 조회 종료 시각 (UTC ISO-8601, 포함)", example = "2026-12-31T23:59:59Z") Instant to,
            @Parameter(description = "회차 판매 상태 필터", example = "OPEN") ScheduleStatus status,
            @Parameter(description = "0-based 페이지 번호", example = "0") int page,
            @Parameter(description = "페이지 크기 (최대 100으로 상한 보정)", example = "20") int size,
            @Parameter(
                            description = "정렬 기준 (허용 필드: createdAt, title, id / 기본값: createdAt,desc)",
                            example = "createdAt,desc")
                    String sort);

    @Operation(summary = "공개 행사 상세 조회", description = "인증 여부와 무관하게 행사 상세 정보, 이미지 URL 목록, 회차 및 등급별 좌석 요약을 조회합니다.")
    @SecurityRequirements
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "행사 상세 조회 성공"),
        @ApiResponse(responseCode = "404", description = "행사를 찾을 수 없음")
    })
    EventDetailResponse getEventDetail(@Parameter(description = "조회할 행사 식별자", example = "1") Long eventId);
}
