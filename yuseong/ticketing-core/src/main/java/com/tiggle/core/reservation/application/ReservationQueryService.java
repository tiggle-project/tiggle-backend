package com.tiggle.core.reservation.application;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.util.Pageables;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 구매자의 내 예약 목록과 예약 상세 조회를 전담하는 읽기 전용 서비스입니다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReservationQueryService {

    // V7 복합 인덱스 순서에 맞춰 최신순(createdAt DESC, id DESC) 정렬을 고정 적용합니다.
    private static final Sort LATEST_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ReservationRepository reservationRepository;

    /** 구매자의 예약 목록을 최신순으로 조회하고 현재 페이지의 예약별 좌석 수를 한 번의 쿼리로 일괄 집계해 조합합니다. */
    public PageResponse<ReservationSummary> getMyReservations(
            Long memberId, ReservationStatus status, int page, int size) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        Pageable pageable = Pageables.normalize(page, size, LATEST_SORT);

        Page<Reservation> reservationPage = status == null
                ? reservationRepository.findByMemberId(memberId, pageable)
                : reservationRepository.findByMemberIdAndStatus(memberId, status, pageable);

        if (reservationPage.isEmpty()) {
            return PageResponse.from(reservationPage.map(reservation -> ReservationSummary.from(reservation, 0L)));
        }

        List<Long> reservationIds =
                reservationPage.getContent().stream().map(Reservation::getId).toList();
        Map<Long, Long> seatCountsByReservationId = loadSeatCountsByReservationId(reservationIds);

        Page<ReservationSummary> summaryPage = reservationPage.map(reservation ->
                ReservationSummary.from(reservation, seatCountsByReservationId.getOrDefault(reservation.getId(), 0L)));
        return PageResponse.from(summaryPage);
    }

    /** 본인 예약의 상세 정보와 좌석 스냅샷을 N+1 없이 조회하고 소유자 일치 여부를 검증합니다. */
    public ReservationDetail getReservationDetail(Long memberId, Long reservationId) {
        Objects.requireNonNull(memberId, "memberId must not be null");
        Objects.requireNonNull(reservationId, "reservationId must not be null");

        Reservation reservation = reservationRepository
                .findWithSeatsById(reservationId)
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND));
        reservation.validateOwner(memberId);
        return ReservationDetail.from(reservation);
    }

    private Map<Long, Long> loadSeatCountsByReservationId(List<Long> reservationIds) {
        Map<Long, Long> seatCountsByReservationId = new HashMap<>(reservationIds.size());
        for (ReservationRepository.ReservationSeatCount row :
                reservationRepository.countSeatsByReservationIds(reservationIds)) {
            seatCountsByReservationId.put(row.getReservationId(), row.getSeatCount());
        }
        return seatCountsByReservationId;
    }
}
