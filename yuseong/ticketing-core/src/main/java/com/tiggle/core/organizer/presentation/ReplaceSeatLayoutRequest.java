package com.tiggle.core.organizer.presentation;

import com.tiggle.core.organizer.application.ReplaceSeatLayoutCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 회차 좌석 배치와 등급별 가격 일괄 교체 요청 본문 DTO입니다. */
@Schema(description = "좌석 배치 및 등급별 가격 일괄 교체 요청")
public record ReplaceSeatLayoutRequest(
        @Schema(description = "좌석 등급 및 가격 목록 (최대 20개)")
        @NotEmpty(message = "좌석 등급 목록은 비어 있을 수 없습니다.")
        @Size(
                max = ReplaceSeatLayoutCommand.MAX_GRADES_PER_SCHEDULE,
                message = "좌석 등급은 최대 " + ReplaceSeatLayoutCommand.MAX_GRADES_PER_SCHEDULE + "개까지 등록할 수 있습니다.")
        List<@NotNull(message = "좌석 등급 항목은 비어 있을 수 없습니다.") @Valid SeatGradeItem> grades,

        @Schema(description = "개별 좌석 배치 목록 (최대 20,000석)")
        @NotEmpty(message = "좌석 목록은 비어 있을 수 없습니다.")
        @Size(
                max = ReplaceSeatLayoutCommand.MAX_SEATS_PER_SCHEDULE,
                message = "좌석은 최대 " + ReplaceSeatLayoutCommand.MAX_SEATS_PER_SCHEDULE + "석까지 등록할 수 있습니다.")
        List<@NotNull(message = "좌석 항목은 비어 있을 수 없습니다.") @Valid SeatItem> seats) {

    public ReplaceSeatLayoutCommand toCommand() {
        List<ReplaceSeatLayoutCommand.GradeInput> gradeInputs = grades.stream()
                .map(item -> new ReplaceSeatLayoutCommand.GradeInput(item.name(), item.price()))
                .toList();
        List<ReplaceSeatLayoutCommand.SeatInput> seatInputs = seats.stream()
                .map(item -> new ReplaceSeatLayoutCommand.SeatInput(
                        item.section(), item.rowLabel(), item.seatNumber(), item.gradeName()))
                .toList();
        return new ReplaceSeatLayoutCommand(gradeInputs, seatInputs);
    }

    /** 좌석 등급과 가격 요청 항목입니다. */
    @Schema(description = "좌석 등급 항목")
    public record SeatGradeItem(
            @Schema(description = "등급명", example = "VIP")
            @NotBlank(message = "등급명은 필수입니다.")
            @Size(max = 50, message = "등급명은 50자를 초과할 수 없습니다.")
            String name,

            @Schema(description = "가격 (원)", example = "150000")
            @NotNull(message = "가격은 필수입니다.")
            @Positive(message = "가격은 1원 이상이어야 합니다.")
            Integer price) {}

    /** 개별 좌석 좌표와 등급 참조 요청 항목입니다. */
    @Schema(description = "개별 좌석 항목")
    public record SeatItem(
            @Schema(description = "구역", example = "A")
            @NotBlank(message = "구역은 필수입니다.")
            @Size(max = 50, message = "구역은 50자를 초과할 수 없습니다.")
            String section,

            @Schema(description = "열", example = "1")
            @NotBlank(message = "열은 필수입니다.")
            @Size(max = 20, message = "열은 20자를 초과할 수 없습니다.")
            String rowLabel,

            @Schema(description = "좌석 번호", example = "10")
            @NotBlank(message = "좌석 번호는 필수입니다.")
            @Size(max = 20, message = "좌석 번호는 20자를 초과할 수 없습니다.")
            String seatNumber,

            @Schema(description = "참조 등급명", example = "VIP")
            @NotBlank(message = "등급명은 필수입니다.")
            @Size(max = 50, message = "등급명은 50자를 초과할 수 없습니다.")
            String gradeName) {}
}
