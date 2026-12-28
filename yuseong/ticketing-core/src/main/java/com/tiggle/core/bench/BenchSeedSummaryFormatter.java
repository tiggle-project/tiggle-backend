package com.tiggle.core.bench;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.bench.BenchSeedResult.GradeSeatSummary;
import com.tiggle.core.bench.BenchSeedResult.HotSeatTarget;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 벤치마크 시딩 결과를 콘솔 요약 문자열로 포맷하고 선택적으로 JSON 매니페스트 파일에 저장합니다. */
@Component
@Profile("bench-seed")
@RequiredArgsConstructor
public class BenchSeedSummaryFormatter {

    private static final int MAX_HOT_SEATS_PREVIEW = 20;

    private final ObjectMapper objectMapper;

    /** 생성된 분포와 식별자, 좌석 및 예약 집계를 사람이 읽기 쉬운 콘솔 요약 텍스트로 변환합니다. */
    public String formatConsoleSummary(BenchSeedResult result) {
        StringBuilder builder = new StringBuilder();
        builder.append("=== 벤치마크 데이터 시딩 완료 ===\n");
        builder.append("분포: ").append(result.distribution()).append('\n');
        builder.append("행사 ID: ").append(result.eventId()).append('\n');
        builder.append("회차 ID: ").append(result.scheduleId()).append('\n');
        builder.append("구매자 수: ")
                .append(result.buyerCount())
                .append(" (ID 범위: ")
                .append(result.firstBuyerId())
                .append("에서 ")
                .append(result.lastBuyerId())
                .append("까지)\n");
        if (result.soldHolderMemberId() != null) {
            builder.append("사전 점유 더미 구매자 ID: ")
                    .append(result.soldHolderMemberId())
                    .append('\n');
        }
        builder.append("전체 좌석: ")
                .append(result.totalSeats())
                .append(" (AVAILABLE: ")
                .append(result.availableSeats())
                .append(", HELD: ")
                .append(result.heldSeats())
                .append(", SOLD: ")
                .append(result.soldSeats())
                .append(")\n");
        builder.append("사전 CONFIRMED 예약 수: ")
                .append(result.confirmedReservationCount())
                .append('\n');
        builder.append("등급별 분포:\n");
        for (GradeSeatSummary grade : result.gradeSummaries()) {
            builder.append("  - ")
                    .append(grade.name())
                    .append(" (구역 ")
                    .append(grade.section())
                    .append(", ")
                    .append(grade.price())
                    .append("원, 등급 ID ")
                    .append(grade.gradeId())
                    .append("): 전체 ")
                    .append(grade.totalSeats())
                    .append(", AVAILABLE ")
                    .append(grade.availableSeats())
                    .append(", SOLD ")
                    .append(grade.soldSeats())
                    .append('\n');
        }
        appendHotSeatPreview(builder, result.hotAvailableSeats());
        builder.append("소요 시간: ").append(result.elapsedMillis()).append("ms");
        return builder.toString();
    }

    /** 지정된 경로에 벤치마크 시딩 결과 메타데이터를 JSON 형식으로 기록합니다. */
    public void writeJsonManifest(BenchSeedResult result, Path outputPath) {
        try {
            Path parent = outputPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            byte[] json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(result);
            Files.write(outputPath, json);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to write bench seed manifest to " + outputPath, ex);
        }
    }

    private void appendHotSeatPreview(StringBuilder builder, List<HotSeatTarget> hotTargets) {
        if (hotTargets.isEmpty()) {
            return;
        }
        builder.append("HOT 가용 좌석 목록 (총 ").append(hotTargets.size()).append("석):\n");
        int previewCount = Math.min(MAX_HOT_SEATS_PREVIEW, hotTargets.size());
        for (int i = 0; i < previewCount; i++) {
            HotSeatTarget target = hotTargets.get(i);
            builder.append("  - ID ")
                    .append(target.seatId())
                    .append(" (")
                    .append(target.section())
                    .append('-')
                    .append(target.rowLabel())
                    .append('-')
                    .append(target.seatNumber())
                    .append(", ")
                    .append(target.gradeName())
                    .append(", ")
                    .append(target.price())
                    .append("원)\n");
        }
        if (hotTargets.size() > previewCount) {
            builder.append("  - 외 ").append(hotTargets.size() - previewCount).append("석\n");
        }
    }
}
