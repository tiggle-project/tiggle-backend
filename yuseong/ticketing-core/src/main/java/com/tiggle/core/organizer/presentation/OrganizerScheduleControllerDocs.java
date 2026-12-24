package com.tiggle.core.organizer.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

/** 주최자 회차 및 좌석 배치 관리 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Organizer Schedule", description = "주최자 회차 등록 및 좌석 배치 관리 API")
public interface OrganizerScheduleControllerDocs {

    @Operation(summary = "회차 등록", description = "소유 주최자가 행사에 SCHEDULED 상태의 회차를 등록합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "회차 등록 성공 및 Location 헤더 반환"),
        @ApiResponse(responseCode = "400", description = "입력값 누락 또는 예매 시각 선후 정책 위반"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "ORGANIZER 권한 없음 또는 타 주최자의 행사"),
        @ApiResponse(responseCode = "404", description = "행사를 찾을 수 없음")
    })
    ResponseEntity<ScheduleResponse> createSchedule(
            @Parameter(hidden = true) Long organizerId,
            @Parameter(description = "회차를 등록할 행사 식별자", example = "1") Long eventId,
            CreateScheduleRequest request);

    @Operation(
            summary = "좌석 배치, 등급, 가격 일괄 등록",
            description = "소유 주최자가 SCHEDULED 상태 회차의 좌석 등급별 가격과 좌석 배치를 전체 교체 방식으로 일괄 등록합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "좌석 배치 일괄 등록 성공 및 등급별 요약 반환"),
        @ApiResponse(
                responseCode = "400",
                description = "빈 목록, 등급(20개) 또는 좌석(20,000석) 상한 초과, 0 이하 가격, 중복 등급명, 중복 좌석 좌표 또는 미정의 등급 참조"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "ORGANIZER 권한 없음 또는 타 주최자의 회차"),
        @ApiResponse(responseCode = "404", description = "회차를 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "OPEN 또는 CLOSED 회차이거나 동시 수정 충돌")
    })
    SeatLayoutResponse replaceSeatLayout(
            @Parameter(hidden = true) Long organizerId,
            @Parameter(description = "좌석을 일괄 등록할 회차 식별자", example = "1") Long scheduleId,
            ReplaceSeatLayoutRequest request);
}
