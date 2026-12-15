package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.Test;

class SeatDomainTest {

    @Test
    void 유효한_등급명과_양수_가격으로_좌석_등급을_생성한다() {
        SeatGrade grade =
                SeatGrade.builder().scheduleId(1L).name("  VIP  ").price(150000).build();

        assertThat(grade.getScheduleId()).isEqualTo(1L);
        assertThat(grade.getName()).isEqualTo("VIP");
        assertThat(grade.getPrice()).isEqualTo(150000);
    }

    @Test
    void 좌석_등급명이_비어_있거나_가격이_0_이하이면_예외가_발생한다() {
        assertThatThrownBy(() -> SeatGrade.builder()
                        .scheduleId(1L)
                        .name(" ")
                        .price(10000)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        assertThatThrownBy(() ->
                        SeatGrade.builder().scheduleId(1L).name("R").price(0).build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        assertThatThrownBy(() -> SeatGrade.builder()
                        .scheduleId(1L)
                        .name("R")
                        .price(-1000)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);
    }

    @Test
    void 유효한_좌표로_좌석을_생성하면_AVAILABLE_상태로_초기화된다() {
        Seat seat = Seat.builder()
                .scheduleId(1L)
                .seatGradeId(10L)
                .section(" A ")
                .rowLabel(" 1 ")
                .seatNumber(" 12 ")
                .build();

        assertThat(seat.getScheduleId()).isEqualTo(1L);
        assertThat(seat.getSeatGradeId()).isEqualTo(10L);
        assertThat(seat.getSection()).isEqualTo("A");
        assertThat(seat.getRowLabel()).isEqualTo("1");
        assertThat(seat.getSeatNumber()).isEqualTo("12");
        assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    void 좌석_좌표가_하나라도_비어_있으면_예외가_발생한다() {
        assertThatThrownBy(() -> Seat.builder()
                        .scheduleId(1L)
                        .seatGradeId(10L)
                        .section("")
                        .rowLabel("1")
                        .seatNumber("12")
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        assertThatThrownBy(() -> Seat.builder()
                        .scheduleId(1L)
                        .seatGradeId(10L)
                        .section("A")
                        .rowLabel("   ")
                        .seatNumber("12")
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        assertThatThrownBy(() -> Seat.builder()
                        .scheduleId(1L)
                        .seatGradeId(10L)
                        .section("A")
                        .rowLabel("1")
                        .seatNumber(null)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);
    }
}
