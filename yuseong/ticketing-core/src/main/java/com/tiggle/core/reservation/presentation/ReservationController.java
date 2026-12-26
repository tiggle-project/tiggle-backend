package com.tiggle.core.reservation.presentation;

import com.tiggle.core.auth.api.CurrentMemberId;
import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.reservation.application.CancelReservationCommand;
import com.tiggle.core.reservation.application.ReservationCommandService;
import com.tiggle.core.reservation.application.ReservationDetail;
import com.tiggle.core.reservation.application.ReservationQueryService;
import com.tiggle.core.reservation.application.ReservationSummary;
import com.tiggle.core.reservation.domain.ReservationStatus;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 구매자의 좌석 선점, 예약 조회 및 결제 전 예약 취소 HTTP 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/reservations")
@RequiredArgsConstructor
public class ReservationController implements ReservationControllerDocs {

    private final ReservationCommandService reservationCommandService;
    private final ReservationQueryService reservationQueryService;

    @Override
    @PostMapping
    public ResponseEntity<ReservationDetailResponse> createReservation(
            @CurrentMemberId Long memberId, @Valid @RequestBody CreateReservationRequest request) {
        ReservationDetail created = reservationCommandService.createReservation(request.toCommand(memberId));
        return ResponseEntity.created(URI.create("/api/v1/reservations/" + created.id()))
                .body(ReservationDetailResponse.from(created));
    }

    @Override
    @GetMapping
    public PageResponse<ReservationSummaryResponse> getMyReservations(
            @CurrentMemberId Long memberId,
            @RequestParam(required = false) ReservationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        PageResponse<ReservationSummary> summaries =
                reservationQueryService.getMyReservations(memberId, status, page, size);
        List<ReservationSummaryResponse> items =
                summaries.items().stream().map(ReservationSummaryResponse::from).toList();
        return new PageResponse<>(
                items,
                summaries.page(),
                summaries.size(),
                summaries.totalElements(),
                summaries.totalPages(),
                summaries.hasNext());
    }

    @Override
    @GetMapping("/{reservationId}")
    public ReservationDetailResponse getReservationDetail(
            @CurrentMemberId Long memberId, @PathVariable Long reservationId) {
        ReservationDetail detail = reservationQueryService.getReservationDetail(memberId, reservationId);
        return ReservationDetailResponse.from(detail);
    }

    @Override
    @PostMapping("/{reservationId}/cancel")
    public ReservationDetailResponse cancelReservation(
            @CurrentMemberId Long memberId, @PathVariable Long reservationId) {
        CancelReservationCommand command = CancelReservationCommand.builder()
                .memberId(memberId)
                .reservationId(reservationId)
                .build();
        ReservationDetail canceled = reservationCommandService.cancelReservation(command);
        return ReservationDetailResponse.from(canceled);
    }
}
