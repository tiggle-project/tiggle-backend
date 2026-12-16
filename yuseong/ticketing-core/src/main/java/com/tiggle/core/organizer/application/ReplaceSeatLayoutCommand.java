package com.tiggle.core.organizer.application;

import java.util.List;

/** 회차 좌석 배치와 등급별 가격 일괄 교체 유스케이스 입력을 전달하는 애플리케이션 명령입니다. */
public record ReplaceSeatLayoutCommand(List<GradeInput> grades, List<SeatInput> seats) {

    public ReplaceSeatLayoutCommand {
        grades = grades == null ? List.of() : List.copyOf(grades);
        seats = seats == null ? List.of() : List.copyOf(seats);
    }

    /** 좌석 등급과 가격 입력 항목입니다. */
    public record GradeInput(String name, Integer price) {}

    /** 개별 좌석 좌표와 등급 참조 입력 항목입니다. */
    public record SeatInput(String section, String rowLabel, String seatNumber, String gradeName) {}
}
