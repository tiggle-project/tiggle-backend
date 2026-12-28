package com.tiggle.core.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import com.tiggle.core.common.error.BusinessException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReservationTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plusSeconds(300);

    @Test
    @DisplayName("유효한 좌석 스냅샷으로 예약을 생성하면 PENDING 상태와 총액과 불변 좌석 목록이 설정된다")
    void createsPendingReservationWithTotalAmountAndImmutableSeats() {
        ReservationSeatSnapshot firstSeat = createSnapshot(101L, "A", "1", "1", "VIP", 150_000);
        ReservationSeatSnapshot secondSeat = createSnapshot(102L, "A", "1", "2", "R", 120_000);

        Reservation reservation = Reservation.builder()
                .memberId(10L)
                .scheduleId(20L)
                .seatSnapshots(List.of(firstSeat, secondSeat))
                .now(NOW)
                .expiresAt(EXPIRES_AT)
                .build();

        assertThat(reservation.getMemberId()).isEqualTo(10L);
        assertThat(reservation.getScheduleId()).isEqualTo(20L);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(reservation.getTotalAmount()).isEqualTo(270_000L);
        assertThat(reservation.getExpiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(reservation.getConfirmedAt()).isNull();
        assertThat(reservation.getExpiredAt()).isNull();
        assertThat(reservation.getCanceledAt()).isNull();
        assertThat(reservation.getSeats()).hasSize(2);
        assertThat(reservation.getSeats())
                .extracting(
                        ReservationSeat::getSeatId,
                        ReservationSeat::getSection,
                        ReservationSeat::getRowLabel,
                        ReservationSeat::getSeatNumber,
                        ReservationSeat::getSeatGradeName,
                        ReservationSeat::getPrice)
                .containsExactly(tuple(101L, "A", "1", "1", "VIP", 150_000), tuple(102L, "A", "1", "2", "R", 120_000));
        assertThat(reservation.getSeats())
                .allSatisfy(seat -> assertThat(seat.getReservation()).isSameAs(reservation));
        assertThatThrownBy(() -> reservation.getSeats().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("좌석 목록이 비어 있거나 최대 좌석 수를 초과하면 예외가 발생한다")
    void rejectsEmptyOrTooManySeatSnapshots() {
        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(List.of())
                        .now(NOW)
                        .expiresAt(EXPIRES_AT)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        List<ReservationSeatSnapshot> fiveSeats = List.of(
                createSnapshot(1L, "A", "1", "1", "VIP", 100_000),
                createSnapshot(2L, "A", "1", "2", "VIP", 100_000),
                createSnapshot(3L, "A", "1", "3", "VIP", 100_000),
                createSnapshot(4L, "A", "1", "4", "VIP", 100_000),
                createSnapshot(5L, "A", "1", "5", "VIP", 100_000));

        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(fiveSeats)
                        .now(NOW)
                        .expiresAt(EXPIRES_AT)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("외부에서 지정한 최대 좌석 수 정책을 적용하고 1 미만은 거절한다")
    void appliesConfiguredMaxSeatsAndRejectsLessThanOne() {
        List<ReservationSeatSnapshot> threeSeats = List.of(
                createSnapshot(1L, "A", "1", "1", "VIP", 100_000),
                createSnapshot(2L, "A", "1", "2", "VIP", 100_000),
                createSnapshot(3L, "A", "1", "3", "VIP", 100_000));

        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(threeSeats)
                        .now(NOW)
                        .expiresAt(EXPIRES_AT)
                        .maxSeats(2)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(List.of(createSnapshot(1L, "A", "1", "1", "VIP", 100_000)))
                        .now(NOW)
                        .expiresAt(EXPIRES_AT)
                        .maxSeats(0)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        Reservation allowed = Reservation.builder()
                .memberId(10L)
                .scheduleId(20L)
                .seatSnapshots(threeSeats)
                .now(NOW)
                .expiresAt(EXPIRES_AT)
                .maxSeats(5)
                .build();

        assertThat(allowed.getSeats()).hasSize(3);
        assertThat(allowed.getTotalAmount()).isEqualTo(300_000L);
    }

    @Test
    @DisplayName("중복된 좌석 식별자가 포함되거나 만료 시각이 기준 시각 이하이면 예외가 발생한다")
    void rejectsDuplicateSeatIdsOrNonFutureExpiresAt() {
        ReservationSeatSnapshot seat = createSnapshot(101L, "A", "1", "1", "VIP", 100_000);
        ReservationSeatSnapshot duplicateSeat = createSnapshot(101L, "A", "1", "1", "VIP", 100_000);

        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(List.of(seat, duplicateSeat))
                        .now(NOW)
                        .expiresAt(EXPIRES_AT)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(List.of(seat))
                        .now(NOW)
                        .expiresAt(NOW)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(List.of(seat))
                        .now(NOW)
                        .expiresAt(NOW.minusSeconds(1))
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("총 금액은 INTEGER 최댓값을 넘는 합계도 long으로 정확히 계산된다")
    void calculatesTotalAmountAsLongBeyondIntegerMaxValue() {
        ReservationSeatSnapshot first = createSnapshot(1L, "A", "1", "1", "VVIP", 1_500_000_000);
        ReservationSeatSnapshot second = createSnapshot(2L, "A", "1", "2", "VVIP", 1_500_000_000);

        Reservation reservation = Reservation.builder()
                .memberId(10L)
                .scheduleId(20L)
                .seatSnapshots(List.of(first, second))
                .now(NOW)
                .expiresAt(EXPIRES_AT)
                .build();

        assertThat(reservation.getTotalAmount()).isEqualTo(3_000_000_000L);
    }

    @Test
    @DisplayName("좌석 스냅샷의 필수값이나 가격이 유효하지 않으면 예외가 발생한다")
    void rejectsInvalidSeatSnapshotFields() {
        assertThatThrownBy(() -> createSnapshot(null, "A", "1", "1", "VIP", 100_000))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> createSnapshot(1L, " ", "1", "1", "VIP", 100_000))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> createSnapshot(1L, "A", "1", "1", "VIP", 0))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> createSnapshot(1L, "A".repeat(51), "1", "1", "VIP", 100_000))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> Reservation.builder()
                        .memberId(10L)
                        .scheduleId(20L)
                        .seatSnapshots(Arrays.asList(createSnapshot(1L, "A", "1", "1", "VIP", 100_000), null))
                        .now(NOW)
                        .expiresAt(EXPIRES_AT)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("cancel은 PENDING 상태에서만 CANCELED로 전이하고 만료가 경과한 PENDING도 허용한다")
    void cancelsPendingReservationEvenAfterExpiry() {
        Reservation beforeExpiry = createPendingReservation();
        Instant cancelTime = NOW.plusSeconds(60);

        beforeExpiry.cancel(cancelTime);

        assertThat(beforeExpiry.getStatus()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(beforeExpiry.getCanceledAt()).isEqualTo(cancelTime);

        Reservation afterExpiry = createPendingReservation();
        Instant lateCancelTime = EXPIRES_AT.plusSeconds(600);

        afterExpiry.cancel(lateCancelTime);

        assertThat(afterExpiry.getStatus()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(afterExpiry.getCanceledAt()).isEqualTo(lateCancelTime);
    }

    @Test
    @DisplayName("cancel은 CANCELED, EXPIRED, CONFIRMED 상태에서 409 예외를 발생시킨다")
    void rejectsCancelWhenStatusIsNotPending() {
        Reservation canceled = createPendingReservation();
        canceled.cancel(NOW.plusSeconds(10));

        assertThatThrownBy(() -> canceled.cancel(NOW.plusSeconds(20)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.CANCEL_NOT_ALLOWED);

        Reservation expired = createPendingReservation();
        expired.expire(EXPIRES_AT);

        assertThatThrownBy(() -> expired.cancel(EXPIRES_AT.plusSeconds(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.CANCEL_NOT_ALLOWED);

        Reservation confirmed = createPendingReservation();
        confirmed.confirm(NOW.plusSeconds(10));

        assertThatThrownBy(() -> confirmed.cancel(NOW.plusSeconds(20)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.CANCEL_NOT_ALLOWED);
    }

    @Test
    @DisplayName("expire는 PENDING 상태이고 만료 시각 이상일 때만 EXPIRED로 전이한다")
    void expiresOnlyWhenPendingAndAtOrAfterExpiresAt() {
        Reservation early = createPendingReservation();
        assertThatThrownBy(() -> early.expire(EXPIRES_AT.minusSeconds(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_STATUS_TRANSITION);

        Reservation atBoundary = createPendingReservation();
        atBoundary.expire(EXPIRES_AT);
        assertThat(atBoundary.getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(atBoundary.getExpiredAt()).isEqualTo(EXPIRES_AT);

        assertThatThrownBy(() -> atBoundary.expire(EXPIRES_AT.plusSeconds(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_STATUS_TRANSITION);

        Reservation canceled = createPendingReservation();
        canceled.cancel(NOW.plusSeconds(10));
        assertThatThrownBy(() -> canceled.expire(EXPIRES_AT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    @DisplayName("confirm은 PENDING 상태이고 만료 시각 미만일 때만 CONFIRMED로 전이한다")
    void confirmsOnlyWhenPendingAndBeforeExpiresAt() {
        Reservation reservation = createPendingReservation();
        Instant confirmTime = EXPIRES_AT.minusSeconds(1);

        reservation.confirm(confirmTime);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reservation.getConfirmedAt()).isEqualTo(confirmTime);

        assertThatThrownBy(() -> reservation.confirm(confirmTime))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_STATUS_TRANSITION);

        Reservation atExpiryBoundary = createPendingReservation();
        assertThatThrownBy(() -> atExpiryBoundary.confirm(EXPIRES_AT))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.RESERVATION_EXPIRED);

        Reservation expired = createPendingReservation();
        expired.expire(EXPIRES_AT);
        assertThatThrownBy(() -> expired.confirm(EXPIRES_AT.plusSeconds(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.RESERVATION_EXPIRED);

        Reservation canceled = createPendingReservation();
        canceled.cancel(NOW.plusSeconds(10));
        assertThatThrownBy(() -> canceled.confirm(NOW.plusSeconds(20)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    @DisplayName("validateOwner는 소유자만 통과시키고 타인이나 null이면 403 예외를 발생시킨다")
    void validatesOwnerAndRejectsOtherOrNullRequester() {
        Reservation reservation = createPendingReservation();

        reservation.validateOwner(10L);

        assertThatThrownBy(() -> reservation.validateOwner(99L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.ACCESS_DENIED);

        assertThatThrownBy(() -> reservation.validateOwner(null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ReservationErrorCode.ACCESS_DENIED);
    }

    private Reservation createPendingReservation() {
        return Reservation.builder()
                .memberId(10L)
                .scheduleId(20L)
                .seatSnapshots(List.of(createSnapshot(101L, "A", "1", "1", "VIP", 150_000)))
                .now(NOW)
                .expiresAt(EXPIRES_AT)
                .build();
    }

    private ReservationSeatSnapshot createSnapshot(
            Long seatId, String section, String rowLabel, String seatNumber, String seatGradeName, int price) {
        return ReservationSeatSnapshot.builder()
                .seatId(seatId)
                .section(section)
                .rowLabel(rowLabel)
                .seatNumber(seatNumber)
                .seatGradeName(seatGradeName)
                .price(price)
                .build();
    }
}
