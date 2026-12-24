package com.tiggle.core.organizer.presentation;

import com.tiggle.core.common.dto.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

/** 주최자 행사 관리 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Organizer Event", description = "주최자 행사 등록, 수정 및 조회 API")
public interface OrganizerEventControllerDocs {

    @Operation(summary = "내 행사 목록 조회", description = "ORGANIZER 권한 사용자가 본인이 등록한 행사와 회차별 판매 현황을 조회합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "내 행사 목록 조회 성공"),
        @ApiResponse(responseCode = "400", description = "잘못된 페이지 또는 정렬 파라미터"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "ORGANIZER 권한 없음")
    })
    PageResponse<OrganizerEventSummaryResponse> getMyEvents(
            @Parameter(hidden = true) Long organizerId,
            @Parameter(description = "페이지 번호 (0-based)", example = "0") int page,
            @Parameter(description = "페이지 크기 (기본 20, 최대 100 상한 보정)", example = "20") int size,
            @Parameter(
                            description = "정렬 조건 (허용 필드: createdAt, title, id / 기본 createdAt,desc)",
                            example = "createdAt,desc")
                    String sort);

    @Operation(summary = "행사 등록", description = "ORGANIZER 권한 사용자가 새로운 행사를 등록합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "행사 등록 성공 및 Location 헤더 반환"),
        @ApiResponse(responseCode = "400", description = "입력값 검증 실패"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "ORGANIZER 권한 없음")
    })
    ResponseEntity<EventResponse> createEvent(@Parameter(hidden = true) Long organizerId, CreateEventRequest request);

    @Operation(summary = "행사 부분 수정", description = "소유 주최자가 OPEN 또는 CLOSED 회차가 없는 행사의 기본 정보를 부분 수정합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "행사 수정 성공"),
        @ApiResponse(responseCode = "400", description = "빈 수정 요청 또는 입력값 검증 실패"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "ORGANIZER 권한 없음 또는 타 주최자의 행사"),
        @ApiResponse(responseCode = "404", description = "행사를 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "OPEN 또는 CLOSED 회차 존재 또는 동시 수정 충돌")
    })
    EventResponse updateEvent(
            @Parameter(hidden = true) Long organizerId,
            @Parameter(description = "수정할 행사 식별자", example = "1") Long eventId,
            UpdateEventRequest request);
}
