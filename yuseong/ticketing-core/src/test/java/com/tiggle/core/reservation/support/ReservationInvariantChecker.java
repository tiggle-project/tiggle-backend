package com.tiggle.core.reservation.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 예약과 좌석의 3종 불변식을 단일 원본 SQL로 검사하는 테스트 유틸리티입니다.
 */
public class ReservationInvariantChecker {

    public static final String DUPLICATE_ACTIVE_RESERVATION_SEAT = "duplicate_active_reservation_seat";
    public static final String ORPHAN_LOCKED_SEAT = "orphan_locked_seat";
    public static final String ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH = "active_reservation_seat_status_mismatch";

    private static final List<String> EXPECTED_INVARIANTS =
            List.of(DUPLICATE_ACTIVE_RESERVATION_SEAT, ORPHAN_LOCKED_SEAT, ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH);

    private static final String DEFAULT_RELATIVE_SQL_PATH = "scripts/sql/check-reservation-invariants.sql";

    private final JdbcTemplate jdbcTemplate;
    private final String invariantQuery;

    public ReservationInvariantChecker(JdbcTemplate jdbcTemplate) {
        this(jdbcTemplate, resolveDefaultSqlFilePath());
    }

    public ReservationInvariantChecker(JdbcTemplate jdbcTemplate, Path sqlFilePath) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate은 null일 수 없습니다.");
        Path resolvedPath = Objects.requireNonNull(sqlFilePath, "sqlFilePath는 null일 수 없습니다.");
        this.invariantQuery = readSqlFile(resolvedPath);
    }

    public Map<String, Long> check() {
        Map<String, Long> results = new LinkedHashMap<>();
        jdbcTemplate.query(invariantQuery, rs -> {
            String invariantName = rs.getString("invariant_name");
            long violationCount = rs.getLong("violation_count");
            // 동일한 불변식 이름이 중복 반환될 때 위반 건수가 조용히 덮어써지는 문제를 막습니다.
            Long previous = results.put(invariantName, violationCount);
            if (previous != null) {
                throw new IllegalStateException("불변식 검사 결과에 중복 항목이 있습니다. duplicate=" + invariantName);
            }
        });

        // SQL 수정으로 검사 항목이 누락되는 일을 막기 위해 기대한 3종 불변식이 모두 반환되었는지 확인합니다.
        for (String expected : EXPECTED_INVARIANTS) {
            if (!results.containsKey(expected)) {
                throw new IllegalStateException("불변식 검사 결과에 필수 항목이 누락되었습니다. missing=" + expected);
            }
        }
        return Map.copyOf(results);
    }

    public void assertNoViolations() {
        Map<String, Long> results = check();
        Map<String, Long> violations = new LinkedHashMap<>();
        for (Map.Entry<String, Long> entry : results.entrySet()) {
            if (entry.getValue() > 0L) {
                violations.put(entry.getKey(), entry.getValue());
            }
        }

        if (!violations.isEmpty()) {
            throw new AssertionError("예약과 좌석의 불변식 검사에 실패했습니다. violations=" + violations);
        }
    }

    private static Path resolveDefaultSqlFilePath() {
        // Gradle 모듈 실행(ticketing-core/)과 루트 실행 모두에서 동일한 단일 원본 SQL을 찾도록 상위 경로까지 확인합니다.
        List<Path> candidates = List.of(
                Path.of(DEFAULT_RELATIVE_SQL_PATH).toAbsolutePath().normalize(),
                Path.of("..", DEFAULT_RELATIVE_SQL_PATH).toAbsolutePath().normalize());
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("불변식 검사 SQL 파일을 찾을 수 없습니다. candidates=" + candidates);
    }

    private static String readSqlFile(Path sqlFilePath) {
        try {
            return Files.readString(sqlFilePath, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("불변식 검사 SQL 파일을 읽지 못했습니다. path=" + sqlFilePath, ex);
        }
    }
}
