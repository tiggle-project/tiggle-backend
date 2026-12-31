package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SeatTest {

    @Test
    @DisplayName("AVAILABLE 상태의 좌석을 선점 가능 여부만 검증하면 상태를 바꾸지 않고 통과한다")
    void validatesAvailableSeatWithoutMutatingStatus() {
        Seat seat = createSeat();

        seat.validateAvailableForHold();

        assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    @DisplayName("이미 HELD이거나 SOLD인 좌석을 선점 가능 여부로 검증하면 SEAT_NOT_AVAILABLE 예외를 던진다")
    void rejectsValidationWhenSeatIsNotAvailable() {
        Seat heldSeat = createSeat();
        ReflectionTestUtils.setField(heldSeat, "status", SeatStatus.HELD);

        Seat soldSeat = createSeat();
        ReflectionTestUtils.setField(soldSeat, "status", SeatStatus.SOLD);

        assertThatThrownBy(heldSeat::validateAvailableForHold)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);
        assertThatThrownBy(soldSeat::validateAvailableForHold)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);
    }

    @Test
    @DisplayName("AVAILABLE 상태의 좌석을 선점하면 HELD 상태로 전환된다")
    void holdsAvailableSeat() {
        Seat seat = createSeat();

        seat.hold();

        assertThat(seat.getStatus()).isEqualTo(SeatStatus.HELD);
    }

    @Test
    @DisplayName("이미 HELD 상태인 좌석을 선점하려 하면 SEAT_NOT_AVAILABLE 예외를 던진다")
    void rejectsHoldWhenSeatIsAlreadyHeld() {
        Seat seat = createSeat();
        ReflectionTestUtils.setField(seat, "status", SeatStatus.HELD);

        assertThatThrownBy(seat::hold)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);
    }

    @Test
    @DisplayName("이미 SOLD 상태인 좌석을 선점하려 하면 SEAT_NOT_AVAILABLE 예외를 던진다")
    void rejectsHoldWhenSeatIsAlreadySold() {
        Seat seat = createSeat();
        ReflectionTestUtils.setField(seat, "status", SeatStatus.SOLD);

        assertThatThrownBy(seat::hold)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_NOT_AVAILABLE);
    }

    @Test
    @DisplayName("HELD 상태의 좌석을 해제하면 AVAILABLE 상태로 복귀한다")
    void releasesHeldSeat() {
        Seat seat = createSeat();
        ReflectionTestUtils.setField(seat, "status", SeatStatus.HELD);

        seat.release();

        assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    @DisplayName("AVAILABLE 상태의 좌석을 해제하려 하면 INVALID_SEAT_STATUS_TRANSITION 예외를 던진다")
    void rejectsReleaseWhenSeatIsAvailable() {
        Seat seat = createSeat();

        assertThatThrownBy(seat::release)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_STATUS_TRANSITION);
    }

    @Test
    @DisplayName("SOLD 상태의 좌석을 해제하려 하면 INVALID_SEAT_STATUS_TRANSITION 예외를 던진다")
    void rejectsReleaseWhenSeatIsSold() {
        Seat seat = createSeat();
        ReflectionTestUtils.setField(seat, "status", SeatStatus.SOLD);

        assertThatThrownBy(seat::release)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_STATUS_TRANSITION);
    }

    private Seat createSeat() {
        return Seat.builder()
                .scheduleId(10L)
                .seatGradeId(100L)
                .section("A")
                .rowLabel("1")
                .seatNumber("1")
                .build();
    }
}
