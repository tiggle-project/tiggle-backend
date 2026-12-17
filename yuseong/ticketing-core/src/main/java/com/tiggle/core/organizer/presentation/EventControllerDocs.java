package com.tiggle.core.organizer.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 공개 행사 조회 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Event", description = "공개 행사 조회 API")
public interface EventControllerDocs {

    @Operation(summary = "공개 행사 상세 조회", description = "인증 여부와 무관하게 행사 상세 정보, 이미지 URL 목록, 회차 및 등급별 좌석 요약을 조회합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "행사 상세 조회 성공"),
        @ApiResponse(responseCode = "404", description = "행사를 찾을 수 없음")
    })
    EventDetailResponse getEventDetail(@Parameter(description = "조회할 행사 식별자", example = "1") Long eventId);
}
