package com.tiggle.core.bench;

import java.nio.file.Path;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** bench-seed 프로파일 기동 시 측정용 데이터 시더를 자동 실행하고 요약을 출력하는 러너입니다. */
@Slf4j
@Component
@Profile("bench-seed")
@ConditionalOnProperty(prefix = "tiggle.bench.seed", name = "auto-run", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class BenchDataSeedRunner implements ApplicationRunner {

    private final BenchDataSeeder benchDataSeeder;
    private final BenchSeedProperties properties;
    private final BenchSeedSummaryFormatter summaryFormatter;

    @Override
    public void run(ApplicationArguments args) {
        BenchSeedResult result = benchDataSeeder.seed();
        log.info(
                "벤치마크 데이터 시딩을 완료했습니다. distribution={}, scheduleId={}, totalSeats={}, availableSeats={},"
                        + " soldSeats={}, elapsedMs={}",
                result.distribution(),
                result.scheduleId(),
                result.totalSeats(),
                result.availableSeats(),
                result.soldSeats(),
                result.elapsedMillis());
        System.out.println(summaryFormatter.formatConsoleSummary(result));
        if (properties.hasOutputFile()) {
            Path outputPath = Path.of(properties.outputFile());
            summaryFormatter.writeJsonManifest(result, outputPath);
            log.info("벤치마크 시딩 JSON 매니페스트 파일을 저장했습니다. outputFile={}", outputPath);
        }
    }
}
