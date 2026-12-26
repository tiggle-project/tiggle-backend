package com.tiggle.core.reservation.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

/** 예약 생성, 조회 및 취소 API의 OpenAPI 문서 명세를 정의하는 인터페이스입니다. */
@Tag(name = "Reservation", description = "구매자 좌석 선점, 예약 조회 및 취소 API")
public interface ReservationControllerDocs {

    @Operation(summary = "좌석 선점 및 예약 생성", description = "로그인한 사용자가 예매 가능한 회차의 좌석을 선택해 선점하고 PENDING 예약을 생성합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "좌석 선점 및 예약 생성 성공 및 Location 헤더 반환"),
        @ApiResponse(responseCode = "400", description = "입력값 검증 실패, 최대 좌석 수 초과, 중복 좌석 또는 회차 소속 불일치 좌석"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "404", description = "회차를 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "예매 불가능한 회차 또는 이미 선점되었거나 판매된 좌석 포함")
    })
    ResponseEntity<ReservationDetailResponse> createReservation(
            @Parameter(hidden = true) Long memberId, CreateReservationRequest request);
}
