package com.tiggle.core.reservation.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.dto.PageResponse;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import com.tiggle.core.reservation.domain.Reservation;
import com.tiggle.core.reservation.domain.ReservationErrorCode;
import com.tiggle.core.reservation.domain.ReservationRepository;
import com.tiggle.core.reservation.domain.ReservationSeatSnapshot;
import com.tiggle.core.reservation.domain.ReservationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ReservationQueryServiceTest {

    private static final Instant BASE_TIME = Instant.parse("2026-12-26T12:00:00Z");

    @Mock
    private ReservationRepository reservationRepository;

    @InjectMocks
    private ReservationQueryService reservationQueryService;

    @Test
    @DisplayName("상태 필터 없이 내 예약 목록을 조회하면 최신순 고정 정렬과 1회 좌석 수 일괄 집계로 요약을 반환한다")
    void returnsLatestOrderedSummariesWithBatchedSeatCountsWithoutStatusFilter() {
        Reservation newer = createReservation(102L, 1L, 10L, BASE_TIME.plusSeconds(60), 2);
        Reservation older = createReservation(101L, 1L, 11L, BASE_TIME, 1);
        older.confirm(BASE_TIME.plusSeconds(30));

        Pageable expectedPageable = PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        given(reservationRepository.findByMemberId(eq(1L), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(newer, older), expectedPageable, 2));
        given(reservationRepository.countSeatsByReservationIds(List.of(102L, 101L)))
                .willReturn(List.of(seatCount(102L, 2L), seatCount(101L, 1L)));

        PageResponse<ReservationSummary> response = reservationQueryService.getMyReservations(1L, null, 0, 20);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(reservationRepository).findByMemberId(eq(1L), pageableCaptor.capture());
        verify(reservationRepository, never()).findByMemberIdAndStatus(any(), any(), any());
        verify(reservationRepository).countSeatsByReservationIds(List.of(102L, 101L));

        assertThat(pageableCaptor.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        assertThat(response.totalElements()).isEqualTo(2L);
        assertThat(response.items()).hasSize(2);

        ReservationSummary first = response.items().get(0);
        assertThat(first.id()).isEqualTo(102L);
        assertThat(first.scheduleId()).isEqualTo(10L);
        assertThat(first.status()).isEqualTo(ReservationStatus.PENDING);
        assertThat(first.totalAmount()).isEqualTo(300000L);
        assertThat(first.seatCount()).isEqualTo(2L);
        assertThat(first.confirmedAt()).isNull();
        assertThat(first.expiredAt()).isNull();
        assertThat(first.canceledAt()).isNull();

        ReservationSummary second = response.items().get(1);
        assertThat(second.id()).isEqualTo(101L);
        assertThat(second.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(second.seatCount()).isEqualTo(1L);
        assertThat(second.confirmedAt()).isEqualTo(BASE_TIME.plusSeconds(30));
    }

    @Test
    @DisplayName("상태 필터를 지정하면 해당 상태 조회 메서드를 호출하고 상태 전이 시각을 함께 반환한다")
    void filtersByStatusWhenStatusIsProvided() {
        Reservation canceled = createReservation(201L, 1L, 10L, BASE_TIME, 1);
        Instant canceledAt = BASE_TIME.plusSeconds(90);
        canceled.cancel(canceledAt);

        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        given(reservationRepository.findByMemberIdAndStatus(
                        eq(1L), eq(ReservationStatus.CANCELED), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(canceled), pageable, 1));
        given(reservationRepository.countSeatsByReservationIds(List.of(201L))).willReturn(List.of(seatCount(201L, 1L)));

        PageResponse<ReservationSummary> response =
                reservationQueryService.getMyReservations(1L, ReservationStatus.CANCELED, 0, 20);

        verify(reservationRepository)
                .findByMemberIdAndStatus(eq(1L), eq(ReservationStatus.CANCELED), any(Pageable.class));
        verify(reservationRepository, never()).findByMemberId(any(), any());
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).status()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(response.items().get(0).canceledAt()).isEqualTo(canceledAt);
    }

    @Test
    @DisplayName("조회된 예약 페이지가 비어 있으면 좌석 수 일괄 집계 쿼리를 호출하지 않고 빈 페이지를 반환한다")
    void skipsSeatCountQueryWhenReservationPageIsEmpty() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        given(reservationRepository.findByMemberId(eq(1L), any(Pageable.class))).willReturn(Page.empty(pageable));

        PageResponse<ReservationSummary> response = reservationQueryService.getMyReservations(1L, null, 0, 20);

        assertThat(response.items()).isEmpty();
        assertThat(response.totalElements()).isZero();
        verify(reservationRepository, never()).countSeatsByReservationIds(any());
    }

    @Test
    @DisplayName("페이지 크기가 100을 넘으면 100으로 상한 보정하고 음수 page나 0 이하 size는 400 예외를 던진다")
    void capsPageSizeAt100AndRejectsInvalidPagination() {
        Pageable cappedPageable = PageRequest.of(0, 100, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        given(reservationRepository.findByMemberId(eq(1L), any(Pageable.class))).willReturn(Page.empty(cappedPageable));

        PageResponse<ReservationSummary> response = reservationQueryService.getMyReservations(1L, null, 0, 250);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(reservationRepository).findByMemberId(eq(1L), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(100);
        assertThat(response.size()).isEqualTo(100);

        assertThatThrownBy(() -> reservationQueryService.getMyReservations(1L, null, -1, 20))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> reservationQueryService.getMyReservations(1L, null, 0, 0))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("본인의 예약을 상세 조회하면 좌석 스냅샷을 포함한 상세 모델을 반환한다")
    void returnsReservationDetailForOwner() {
        Reservation reservation = createReservation(301L, 1L, 10L, BASE_TIME, 2);
        given(reservationRepository.findWithSeatsById(301L)).willReturn(Optional.of(reservation));

        ReservationDetail detail = reservationQueryService.getReservationDetail(1L, 301L);

        assertThat(detail.id()).isEqualTo(301L);
        assertThat(detail.scheduleId()).isEqualTo(10L);
        assertThat(detail.status()).isEqualTo(ReservationStatus.PENDING);
        assertThat(detail.totalAmount()).isEqualTo(300000L);
        assertThat(detail.seats()).hasSize(2);
        assertThat(detail.seats().get(0).seatId()).isEqualTo(1001L);
        assertThat(detail.seats().get(1).seatId()).isEqualTo(1002L);
    }

    @Test
    @DisplayName("다른 회원의 예약을 상세 조회하면 403 Forbidden(RSV_ACCESS_DENIED) 예외를 던진다")
    void throwsAccessDeniedWhenRequestingAnotherMembersReservationDetail() {
        Reservation reservation = createReservation(301L, 1L, 10L, BASE_TIME, 1);
        given(reservationRepository.findWithSeatsById(301L)).willReturn(Optional.of(reservation));

        assertThatThrownBy(() -> reservationQueryService.getReservationDetail(2L, 301L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.ACCESS_DENIED);
    }

    @Test
    @DisplayName("존재하지 않는 예약을 상세 조회하면 404 Not Found(RSV_NOT_FOUND) 예외를 던진다")
    void throwsNotFoundWhenReservationDoesNotExist() {
        given(reservationRepository.findWithSeatsById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> reservationQueryService.getReservationDetail(1L, 999L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.RESERVATION_NOT_FOUND);
    }

    @Test
    @DisplayName("페이지 검증에 실패하면 리포지토리를 전혀 호출하지 않는다")
    void doesNotCallRepositoryWhenPaginationIsInvalid() {
        assertThatThrownBy(() -> reservationQueryService.getMyReservations(1L, null, -1, 10))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.INVALID_INPUT);

        verifyNoInteractions(reservationRepository);
    }

    private Reservation createReservation(Long id, Long memberId, Long scheduleId, Instant createdAt, int seatCount) {
        List<ReservationSeatSnapshot> snapshots = java.util.stream.IntStream.rangeClosed(1, seatCount)
                .mapToObj(index -> ReservationSeatSnapshot.builder()
                        .seatId(1000L + index)
                        .section("A")
                        .rowLabel("1")
                        .seatNumber(String.valueOf(index))
                        .seatGradeName("VIP")
                        .price(150000)
                        .build())
                .toList();
        Reservation reservation = Reservation.builder()
                .memberId(memberId)
                .scheduleId(scheduleId)
                .seatSnapshots(snapshots)
                .now(createdAt)
                .expiresAt(createdAt.plusSeconds(300))
                .build();
        ReflectionTestUtils.setField(reservation, "id", id);
        ReflectionTestUtils.setField(reservation, "createdAt", createdAt);
        return reservation;
    }

    private ReservationRepository.ReservationSeatCount seatCount(Long reservationId, long count) {
        return new ReservationRepository.ReservationSeatCount() {
            @Override
            public Long getReservationId() {
                return reservationId;
            }

            @Override
            public long getSeatCount() {
                return count;
            }
        };
    }
}
