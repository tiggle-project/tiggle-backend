package com.tiggle.core.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CheckInvariantsScriptTest {

    private static final Pattern SQL_FILE_PATTERN = Pattern.compile("SQL_FILE=(\\S+)");
    private static final Pattern EXEC_MODE_PATTERN = Pattern.compile("EXEC_MODE=(psql|docker-compose)");

    @Test
    @DisplayName("--dry-run 옵션으로 실행하면 단일 원본 SQL의 절대 경로와 실행 명령을 출력한다")
    void printsDefaultSqlPathAndCommandInDryRunMode() throws Exception {
        Path workingDir = projectRoot();
        Path expectedSqlFile = workingDir.resolve("scripts/sql/check-reservation-invariants.sql");

        ScriptResult result = runScript(workingDir, "--dry-run");

        assertThat(result.exitCode()).as(result.output()).isZero();
        assertThat(result.output()).contains("DRY_RUN:");
        assertThat(result.output()).contains("CMD=");

        Matcher sqlMatcher = SQL_FILE_PATTERN.matcher(result.output());
        assertThat(sqlMatcher.find()).as(result.output()).isTrue();
        assertThat(Path.of(sqlMatcher.group(1))).isAbsolute().isEqualTo(expectedSqlFile);

        Matcher execModeMatcher = EXEC_MODE_PATTERN.matcher(result.output());
        assertThat(execModeMatcher.find()).as(result.output()).isTrue();
        if ("docker-compose".equals(execModeMatcher.group(1))) {
            assertThat(result.output()).contains("< " + expectedSqlFile);
        }
        assertThat(result.output()).contains(" -X ");
    }

    @Test
    @DisplayName("상대 경로 --sql-file을 넘기면 호출 시점 작업 디렉터리 기준 절대 경로로 정규화한다")
    void resolvesRelativeSqlFilePathAgainstCallerWorkingDirectory() throws Exception {
        Path workingDir = projectRoot();
        String relativeSqlPath = "./scripts/sql/check-reservation-invariants.sql";
        Path expectedSqlFile = workingDir.resolve(relativeSqlPath).normalize();

        ScriptResult result = runScript(workingDir, "--sql-file", relativeSqlPath, "--dry-run");

        assertThat(result.exitCode()).as(result.output()).isZero();
        Matcher sqlMatcher = SQL_FILE_PATTERN.matcher(result.output());
        assertThat(sqlMatcher.find()).as(result.output()).isTrue();
        assertThat(Path.of(sqlMatcher.group(1))).isAbsolute().isEqualTo(expectedSqlFile);
    }

    @Test
    @DisplayName("알 수 없는 옵션을 넘기면 비정상적인 종료 코드로 거절한다")
    void rejectsUnknownOptionWithNonZeroExitCode() throws Exception {
        ScriptResult result = runScript(projectRoot(), "--unknown-option");

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.output()).contains("알 수 없는 옵션입니다");
    }

    @Test
    @DisplayName("존재하지 않는 --sql-file이나 정수가 아닌 --port를 넘기면 비정상적인 종료 코드로 거절한다")
    void rejectsMissingSqlFileAndInvalidPort() throws Exception {
        ScriptResult missingSqlResult =
                runScript(projectRoot(), "--sql-file", "./scripts/sql/missing.sql", "--dry-run");
        ScriptResult invalidPortResult = runScript(projectRoot(), "--port", "abc", "--dry-run");

        assertThat(missingSqlResult.exitCode()).isNotZero();
        assertThat(missingSqlResult.output()).contains("SQL 파일을 찾을 수 없습니다");
        assertThat(invalidPortResult.exitCode()).isNotZero();
        assertThat(invalidPortResult.output()).contains("1 이상의 정수여야 합니다");
    }

    @Test
    @DisplayName("호스트 psql이 없는 docker-compose 모드에서 --host나 --port를 넘기면 조용히 무시하지 않고 거절한다")
    void rejectsHostAndPortOptionsInDockerComposeFallbackMode() throws Exception {
        ScriptResult dryRunResult = runScript(projectRoot(), "--dry-run");
        Assumptions.assumeTrue(
                dryRunResult.output().contains("EXEC_MODE=docker-compose"),
                "호스트에 psql이 설치된 환경에서는 docker-compose 폴백 경로가 선택되지 않습니다.");

        ScriptResult hostResult = runScript(projectRoot(), "--host", "127.0.0.1", "--dry-run");
        ScriptResult portResult = runScript(projectRoot(), "--port", "5433", "--dry-run");

        assertThat(hostResult.exitCode()).isNotZero();
        assertThat(hostResult.output()).contains("--host와 --port 옵션을 함께 사용할 수 없습니다");
        assertThat(portResult.exitCode()).isNotZero();
        assertThat(portResult.output()).contains("--host와 --port 옵션을 함께 사용할 수 없습니다");
    }

    private Path projectRoot() {
        return Path.of("..").toAbsolutePath().normalize();
    }

    private ScriptResult runScript(Path workingDir, String... args) throws Exception {
        Path scriptPath = workingDir.resolve("scripts/check-invariants.sh");
        List<String> command = new ArrayList<>();
        command.add(scriptPath.toString());
        command.addAll(List.of(args));

        ProcessBuilder processBuilder = new ProcessBuilder(command);
        processBuilder.directory(workingDir.toFile());
        processBuilder.redirectErrorStream(true);

        Process process = processBuilder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        boolean finished = process.waitFor(10, TimeUnit.SECONDS);

        assertThat(finished).isTrue();
        return new ScriptResult(process.exitValue(), output);
    }

    private record ScriptResult(int exitCode, String output) {}
}
