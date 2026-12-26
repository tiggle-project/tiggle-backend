package com.tiggle.core.reservation.presentation;

import com.tiggle.core.auth.api.CurrentMemberId;
import com.tiggle.core.reservation.application.ReservationCommandService;
import com.tiggle.core.reservation.application.ReservationDetail;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 좌석 선점과 예약 생성 HTTP 요청을 처리하는 REST 컨트롤러입니다. */
@RestController
@RequestMapping("/api/v1/reservations")
@RequiredArgsConstructor
public class ReservationController implements ReservationControllerDocs {

    private final ReservationCommandService reservationCommandService;

    @Override
    @PostMapping
    public ResponseEntity<ReservationDetailResponse> createReservation(
            @CurrentMemberId Long memberId, @Valid @RequestBody CreateReservationRequest request) {
        ReservationDetail created = reservationCommandService.createReservation(request.toCommand(memberId));
        return ResponseEntity.created(URI.create("/api/v1/reservations/" + created.id()))
                .body(ReservationDetailResponse.from(created));
    }
}
