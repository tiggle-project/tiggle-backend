package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SeatDomainTest {

    @Test
    @DisplayName("유효한 등급명과 양수 가격으로 좌석 등급을 생성한다")
    void createsSeatGradeWithTrimmedNameAndPositivePrice() {
        SeatGrade grade =
                SeatGrade.builder().scheduleId(1L).name("  VIP  ").price(150000).build();

        assertThat(grade.getScheduleId()).isEqualTo(1L);
        assertThat(grade.getName()).isEqualTo("VIP");
        assertThat(grade.getPrice()).isEqualTo(150000);
    }

    @Test
    @DisplayName("좌석 등급명이 비어 있거나 가격이 0 이하이면 예외가 발생한다")
    void rejectsBlankGradeNameOrNonPositivePrice() {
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
    @DisplayName("유효한 좌표로 좌석을 생성하면 AVAILABLE 상태로 초기화된다")
    void createsAvailableSeatWithTrimmedCoordinates() {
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
    @DisplayName("좌석 좌표가 하나라도 비어 있으면 예외가 발생한다")
    void rejectsBlankSeatCoordinates() {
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

    @Test
    @DisplayName("좌석 등급명과 좌석 좌표가 최대 길이를 초과하면 예외가 발생한다")
    void rejectsGradeNameAndCoordinatesExceedingMaxLength() {
        String maxGradeName = "V".repeat(SeatGrade.MAX_NAME_LENGTH);
        assertThat(SeatGrade.normalizeName("  " + maxGradeName + "  ")).isEqualTo(maxGradeName);

        String tooLongGradeName = "V".repeat(SeatGrade.MAX_NAME_LENGTH + 1);
        assertThatThrownBy(() -> SeatGrade.normalizeName(tooLongGradeName))
                .isInstanceOf(BusinessException.class)
                .hasMessage("좌석 등급명은 " + SeatGrade.MAX_NAME_LENGTH + "자를 초과할 수 없습니다.")
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        assertThatThrownBy(() -> SeatGrade.validatePrice(0))
                .isInstanceOf(BusinessException.class)
                .hasMessage("좌석 가격은 1원 이상이어야 합니다.")
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_GRADE_INPUT);

        String maxSection = "A".repeat(Seat.MAX_SECTION_LENGTH);
        String maxRowLabel = "R".repeat(Seat.MAX_ROW_LABEL_LENGTH);
        String maxSeatNumber = "1".repeat(Seat.MAX_SEAT_NUMBER_LENGTH);
        assertThat(Seat.normalizeSection(" " + maxSection + " ")).isEqualTo(maxSection);
        assertThat(Seat.normalizeRowLabel(" " + maxRowLabel + " ")).isEqualTo(maxRowLabel);
        assertThat(Seat.normalizeSeatNumber(" " + maxSeatNumber + " ")).isEqualTo(maxSeatNumber);

        assertThatThrownBy(() -> Seat.normalizeSection("A".repeat(Seat.MAX_SECTION_LENGTH + 1)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("구역은(는) " + Seat.MAX_SECTION_LENGTH + "자를 초과할 수 없습니다.")
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        assertThatThrownBy(() -> Seat.normalizeRowLabel("R".repeat(Seat.MAX_ROW_LABEL_LENGTH + 1)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("열은(는) " + Seat.MAX_ROW_LABEL_LENGTH + "자를 초과할 수 없습니다.")
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);

        assertThatThrownBy(() -> Seat.normalizeSeatNumber("1".repeat(Seat.MAX_SEAT_NUMBER_LENGTH + 1)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("좌석 번호은(는) " + Seat.MAX_SEAT_NUMBER_LENGTH + "자를 초과할 수 없습니다.")
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SEAT_INPUT);
    }
}
