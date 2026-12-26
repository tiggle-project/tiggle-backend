package com.tiggle.core.reservation.presentation;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.reservation.domain.ReservationStatus;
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

    @Operation(summary = "내 예약 목록 조회", description = "로그인한 사용자가 본인의 예약 목록을 최신순(createdAt DESC, id DESC)으로 조회합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "내 예약 목록 조회 성공"),
        @ApiResponse(responseCode = "400", description = "잘못된 예약 상태 또는 페이지 파라미터"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰")
    })
    PageResponse<ReservationSummaryResponse> getMyReservations(
            @Parameter(hidden = true) Long memberId,
            @Parameter(description = "예약 상태 필터 (미지정 시 전체 상태 조회)", example = "PENDING") ReservationStatus status,
            @Parameter(description = "페이지 번호 (0-based)", example = "0") int page,
            @Parameter(description = "페이지 크기 (기본 20, 최대 100 상한 보정)", example = "20") int size);

    @Operation(summary = "예약 상세 조회", description = "로그인한 사용자가 본인 예약의 상세 정보와 예매 시점 좌석 스냅샷을 조회합니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "예약 상세 조회 성공"),
        @ApiResponse(responseCode = "400", description = "잘못된 예약 식별자 형식"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "타인의 예약에 대한 접근 거절"),
        @ApiResponse(responseCode = "404", description = "예약을 찾을 수 없음")
    })
    ReservationDetailResponse getReservationDetail(
            @Parameter(hidden = true) Long memberId,
            @Parameter(description = "예약 식별자", example = "100") Long reservationId);

    @Operation(summary = "결제 전 예약 취소", description = "로그인한 사용자가 본인의 PENDING 예약을 취소하고 선점된 좌석을 AVAILABLE 상태로 복귀시킵니다.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "예약 취소 및 좌석 해제 성공"),
        @ApiResponse(responseCode = "400", description = "잘못된 예약 식별자 형식"),
        @ApiResponse(responseCode = "401", description = "인증 실패 또는 유효하지 않은 토큰"),
        @ApiResponse(responseCode = "403", description = "타인의 예약에 대한 취소 거절"),
        @ApiResponse(responseCode = "404", description = "예약을 찾을 수 없음"),
        @ApiResponse(responseCode = "409", description = "PENDING 외 상태의 예약 취소 거절 또는 좌석 해제 상태 불일치")
    })
    ReservationDetailResponse cancelReservation(
            @Parameter(hidden = true) Long memberId,
            @Parameter(description = "예약 식별자", example = "100") Long reservationId);
}
