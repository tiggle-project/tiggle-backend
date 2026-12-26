package com.tiggle.core.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import com.tiggle.core.common.error.BusinessException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReservationTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plusSeconds(300);

    @Test
    void 유효한_좌석_스냅샷으로_예약을_생성하면_PENDING_상태와_총액과_불변_좌석_목록이_설정된다() {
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
    void 좌석_목록이_비어_있거나_최대_좌석_수를_초과하면_예외가_발생한다() {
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
    void 외부에서_지정한_최대_좌석_수_정책을_적용하고_1_미만은_거절한다() {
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
    void 중복된_좌석_식별자가_포함되거나_만료_시각이_기준_시각_이하이면_예외가_발생한다() {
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
    void 총_금액은_INTEGER_최댓값을_넘는_합계도_long으로_정확히_계산된다() {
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
    void 좌석_스냅샷의_필수값이나_가격이_유효하지_않으면_예외가_발생한다() {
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
    void cancel은_PENDING_상태에서만_CANCELED로_전이하고_만료_경과_PENDING도_허용한다() {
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
    void cancel은_CANCELED_EXPIRED_CONFIRMED_상태에서_409_예외를_발생시킨다() {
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
    void expire는_PENDING_상태이고_만료_시각_이상일_때만_EXPIRED로_전이한다() {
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
    void confirm은_PENDING_상태이고_만료_시각_미만일_때만_CONFIRMED로_전이한다() {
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
    void validateOwner는_소유자만_통과시키고_타인이나_null이면_403_예외를_발생시킨다() {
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
