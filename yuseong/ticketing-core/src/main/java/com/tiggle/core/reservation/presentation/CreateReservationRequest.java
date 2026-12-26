package com.tiggle.core.reservation.presentation;

import com.tiggle.core.reservation.application.CreateReservationCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 좌석 선점 및 예약 생성 HTTP 요청 본문을 표현하는 DTO입니다. */
@Schema(description = "좌석 선점 및 예약 생성 요청")
public record CreateReservationRequest(
        @Schema(description = "예매할 회차 식별자", example = "10")
        @NotNull(message = "회차 식별자는 필수입니다.")
        @Positive(message = "회차 식별자는 1 이상이어야 합니다.")
        Long scheduleId,

        @Schema(description = "선점할 좌석 식별자 목록 (1석 이상, 중복 불가)", example = "[1001, 1002]")
        @NotEmpty(message = "좌석은 최소 1석 이상 선택해야 합니다.")
        List<@NotNull(message = "좌석 식별자는 비어 있을 수 없습니다.") @Positive(message = "좌석 식별자는 1 이상이어야 합니다.") Long> seatIds) {

    public CreateReservationRequest {
        // null 원소를 포함한 요청에서도 역직렬화 단계에서 NPE가 나지 않고 Bean Validation이 동작하게 복사합니다.
        seatIds = seatIds == null ? null : Collections.unmodifiableList(new ArrayList<>(seatIds));
    }

    public CreateReservationCommand toCommand(Long memberId) {
        return CreateReservationCommand.builder()
                .memberId(memberId)
                .scheduleId(scheduleId)
                .seatIds(seatIds)
                .build();
    }
}
