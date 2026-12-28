package com.tiggle.core.organizer.application;

import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import java.util.List;
import lombok.Builder;

/** 회차 좌석 배치와 등급별 가격 일괄 교체 유스케이스 입력을 전달하는 애플리케이션 명령입니다. */
@Builder
public record ReplaceSeatLayoutCommand(
        Long organizerId, Long scheduleId, List<SeatGradeInput> grades, List<SeatInput> seats) {

    /** 대량 요청으로 인한 메모리 사용량 급증과 DB INSERT 폭주를 조기에 차단하기 위해 회차당 등급 상한을 제한합니다. */
    public static final int MAX_GRADES_PER_SCHEDULE = 20;

    /** 대량 요청으로 인한 메모리 사용량 급증과 DB INSERT 폭주를 조기에 차단하기 위해 회차당 좌석 상한을 제한합니다. */
    public static final int MAX_SEATS_PER_SCHEDULE = 20_000;

    public static final int MAX_GRADE_NAME_LENGTH = SeatGrade.MAX_NAME_LENGTH;
    public static final int MAX_SECTION_LENGTH = Seat.MAX_SECTION_LENGTH;
    public static final int MAX_ROW_LABEL_LENGTH = Seat.MAX_ROW_LABEL_LENGTH;
    public static final int MAX_SEAT_NUMBER_LENGTH = Seat.MAX_SEAT_NUMBER_LENGTH;

    public ReplaceSeatLayoutCommand {
        grades = grades == null ? List.of() : List.copyOf(grades);
        seats = seats == null ? List.of() : List.copyOf(seats);
    }

    /** 좌석 등급과 가격 입력 항목입니다. */
    public record SeatGradeInput(String name, Integer price) {}

    /** 개별 좌석 좌표와 등급 참조 입력 항목입니다. */
    @Builder
    public record SeatInput(String section, String rowLabel, String seatNumber, String gradeName) {}
}
