package com.tiggle.core.organizer.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 회차 좌석 조회 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Schedule", description = "회차 좌석 조회 API")
public interface ScheduleControllerDocs {

    @Operation(
            summary = "회차 좌석 조회",
            description = "로그인한 사용자가 회차의 서버 시각 기준 유효 상태, 등급별 가격과 잔여석 요약, "
                    + "그리고 좌표 사전순(section, rowLabel, seatNumber 오름차순)으로 정렬된 좌석 배치와 상태를 조회합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "회차 좌석 조회 성공"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "404", description = "회차를 찾을 수 없음")
    })
    ScheduleSeatsResponse getScheduleSeats(@Parameter(description = "좌석을 조회할 회차 식별자", example = "10") Long scheduleId);
}
