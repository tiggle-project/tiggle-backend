package com.tiggle.core.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SeedBenchDataScriptTest {

    private static final Pattern OUTPUT_FILE_ENV_PATTERN = Pattern.compile("TIGGLE_BENCH_SEED_OUTPUT_FILE=(\\S+)");

    @Test
    @DisplayName("상대 경로 --output-file을 넘기면 호출 시점 작업 디렉터리 기준 절대 경로로 변환해 전달한다")
    void resolvesRelativeOutputFileAgainstCallerWorkingDirectory() throws Exception {
        Path workingDir = Path.of("..").toAbsolutePath().normalize();
        Path scriptPath = workingDir.resolve("scripts/seed-bench-data.sh");
        String relativeOutput = "./tmp/bench-hot.json";
        Path expectedAbsoluteOutput = workingDir.resolve(relativeOutput).normalize();

        ProcessBuilder processBuilder = new ProcessBuilder(
                scriptPath.toString(), "--distribution", "HOT", "--output-file", relativeOutput, "--dry-run");
        processBuilder.directory(workingDir.toFile());
        processBuilder.redirectErrorStream(true);

        Process process = processBuilder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(10, TimeUnit.SECONDS);

        assertThat(finished).isTrue();
        assertThat(process.exitValue()).as(output).isZero();

        Matcher matcher = OUTPUT_FILE_ENV_PATTERN.matcher(output);
        assertThat(matcher.find())
                .as("DRY_RUN 출력에 TIGGLE_BENCH_SEED_OUTPUT_FILE 값이 포함되어야 합니다. output=%s", output)
                .isTrue();

        Path actualOutputPath = Path.of(matcher.group(1));
        assertThat(actualOutputPath)
                .as("bootRun 작업 디렉터리(ticketing-core/)와 무관하게 호출 위치 기준 절대 경로여야 합니다.")
                .isAbsolute()
                .isEqualTo(expectedAbsoluteOutput);
    }
}
