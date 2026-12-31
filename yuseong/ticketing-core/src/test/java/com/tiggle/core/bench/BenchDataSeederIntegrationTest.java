package com.tiggle.core.bench;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.bench.BenchSeedResult.GradeSeatSummary;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles({"test", "bench-seed"})
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
            "tiggle.bench.seed.auto-run=false",
            "tiggle.bench.seed.buyer-count=20",
            "tiggle.bench.seed.total-seats=40",
            "tiggle.bench.seed.hot-available-seats=5"
        })
class BenchDataSeederIntegrationTest {

    @Autowired
    private BenchDataSeeder benchDataSeeder;

    @Autowired
    private BenchSeedSummaryFormatter summaryFormatter;

    @Autowired
    private EventScheduleRepository eventScheduleRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private Clock clock;

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("HOT 실행 후 SPREAD로 재실행하면 정합성을 유지한 채 벤치마크 데이터만 선별 교체되고 일반 데이터는 보존된다")
    void seedHotThenSpreadPreservesNonBenchDataAndMaintainsInvariants() throws Exception {
        NonBenchIds nonBench = insertNonBenchFixture();

        try {
            BenchSeedProperties hotProperties = BenchSeedProperties.builder()
                    .autoRun(false)
                    .distribution(BenchDistribution.HOT)
                    .buyerCount(50)
                    .totalSeats(200)
                    .hotAvailableSeats(10)
                    .batchSize(40)
                    .build();

            BenchSeedResult hotResult = benchDataSeeder.seed(hotProperties);

            assertHotResultAndDatabaseInvariants(hotResult);
            assertConsoleAndJsonManifestOutput(hotResult);
            assertNonBenchFixtureIntact(nonBench);

            BenchSeedProperties spreadProperties = BenchSeedProperties.builder()
                    .autoRun(false)
                    .distribution(BenchDistribution.SPREAD)
                    .buyerCount(30)
                    .totalSeats(120)
                    .hotAvailableSeats(10)
                    .batchSize(35)
                    .build();

            BenchSeedResult spreadResult = benchDataSeeder.seed(spreadProperties);

            assertSpreadResultAndCleanup(hotResult, spreadResult);
            assertNonBenchFixtureIntact(nonBench);
        } finally {
            deleteNonBenchFixture(nonBench);
        }
    }

    @Test
    @DisplayName("벤치마크 회원이 일반 행사에 예약을 보유하면 고아 좌석 방지를 위해 시딩을 중단하고 일반 데이터를 보존한다")
    void abortsWhenBenchMemberHoldsNonBenchEventReservation() {
        NonBenchIds nonBench = insertNonBenchFixture();
        CrossEventReservationIds crossIds = insertBenchMemberReservationOnNonBenchSchedule(nonBench);

        try {
            BenchSeedProperties properties = BenchSeedProperties.builder()
                    .autoRun(false)
                    .distribution(BenchDistribution.SPREAD)
                    .buyerCount(10)
                    .totalSeats(20)
                    .hotAvailableSeats(5)
                    .batchSize(10)
                    .build();

            assertThatThrownBy(() -> benchDataSeeder.seed(properties))
                    .as("벤치마크 회원이 일반 행사에 예약을 보유하면 시딩이 예외로 중단되어야 합니다.")
                    .isInstanceOf(IllegalStateException.class);

            assertNonBenchFixtureIntact(nonBench);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM reservations WHERE id = ?", Integer.class, crossIds.reservationId()))
                    .as("일반 행사에 걸린 벤치마크 회원의 예약이 삭제되면 안 됩니다.")
                    .isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT status FROM seats WHERE id = ?", String.class, crossIds.seatId()))
                    .as("예약이 연결된 일반 행사 좌석은 HELD 상태를 유지해야 합니다.")
                    .isEqualTo("HELD");
        } finally {
            deleteCrossEventReservation(crossIds);
            deleteNonBenchFixture(nonBench);
        }
    }

    @Test
    @DisplayName("벤치마크 회원이 일반 행사를 주최자로 소유하면 시딩을 중단하고 일반 행사와 회원을 보존한다")
    void abortsWhenBenchMemberOwnsNonBenchEvent() {
        BenchOwnedNonBenchEventIds ownedIds = insertBenchOrganizerNonBenchEvent();

        try {
            BenchSeedProperties properties = BenchSeedProperties.builder()
                    .autoRun(false)
                    .distribution(BenchDistribution.SPREAD)
                    .buyerCount(10)
                    .totalSeats(20)
                    .hotAvailableSeats(5)
                    .batchSize(10)
                    .build();

            assertThatThrownBy(() -> benchDataSeeder.seed(properties))
                    .as("벤치마크 회원이 일반 행사를 주최자로 소유하면 시딩이 예외로 중단되어야 합니다.")
                    .isInstanceOf(IllegalStateException.class);

            assertThat(jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM events WHERE id = ?", Integer.class, ownedIds.eventId()))
                    .as("벤치마크 회원이 소유한 일반 행사가 삭제되면 안 됩니다.")
                    .isEqualTo(1);
            assertThat(jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM members WHERE id = ?", Integer.class, ownedIds.benchOrganizerId()))
                    .as("일반 행사를 소유한 벤치마크 회원이 삭제되면 안 됩니다.")
                    .isEqualTo(1);
        } finally {
            deleteBenchOrganizerNonBenchEvent(ownedIds);
        }
    }

    private void assertHotResultAndDatabaseInvariants(BenchSeedResult result) {
        assertThat(result.distribution()).isEqualTo(BenchDistribution.HOT);
        assertThat(result.buyerCount()).isEqualTo(50);
        assertThat(result.firstBuyerId()).isPositive();
        assertThat(result.lastBuyerId()).isGreaterThanOrEqualTo(result.firstBuyerId());
        assertThat(result.soldHolderMemberId()).isNotNull().isPositive();
        assertThat(result.totalSeats()).isEqualTo(200);
        assertThat(result.availableSeats()).isEqualTo(10);
        assertThat(result.heldSeats()).isZero();
        assertThat(result.soldSeats()).isEqualTo(190);
        assertThat(result.confirmedReservationCount()).isEqualTo(48);
        assertThat(result.gradeSummaries()).hasSize(4);
        assertThat(result.hotAvailableSeats()).hasSize(10);
        assertThat(result.hotAvailableSeats()).allSatisfy(target -> {
            assertThat(target.section()).isEqualTo("A");
            assertThat(target.gradeName()).isEqualTo("VIP");
        });

        Integer benchBuyerCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE provider_id LIKE 'bench-buyer-%'", Integer.class);
        Integer soldSeatCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM seats WHERE schedule_id = ? AND status = 'SOLD'",
                Integer.class,
                result.scheduleId());
        Integer confirmedReservationSeatCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM reservation_seats rs
                JOIN reservations r ON r.id = rs.reservation_id
                WHERE r.schedule_id = ? AND r.status = 'CONFIRMED'
                """, Integer.class, result.scheduleId());
        Integer confirmedReservationByOtherCount =
                jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM reservations
                WHERE schedule_id = ? AND member_id <> ?
                """, Integer.class, result.scheduleId(), result.soldHolderMemberId());

        assertThat(benchBuyerCount).isEqualTo(50);
        assertThat(soldSeatCount).isEqualTo(190);
        assertThat(confirmedReservationSeatCount).isEqualTo(soldSeatCount);
        assertThat(confirmedReservationByOtherCount).isZero();

        Integer invertedTimestampCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM reservations
                WHERE schedule_id = ?
                  AND status = 'CONFIRMED'
                  AND (created_at > confirmed_at OR confirmed_at >= expires_at OR updated_at < confirmed_at)
                """, Integer.class, result.scheduleId());
        assertThat(invertedTimestampCount)
                .as(
                        "사전 CONFIRMED 예약은 created_at <= confirmed_at < expires_at 및 updated_at >= confirmed_at 순서를 지켜야 합니다.")
                .isZero();

        Instant now = clock.instant();
        EventSchedule schedule =
                eventScheduleRepository.findById(result.scheduleId()).orElseThrow();
        assertThat(schedule.effectiveStatus(now)).isEqualTo(ScheduleStatus.OPEN);
        assertThat(schedule.isBookableAt(now)).isTrue();
    }

    private void assertConsoleAndJsonManifestOutput(BenchSeedResult result) throws Exception {
        String consoleSummary = summaryFormatter.formatConsoleSummary(result);
        assertThat(consoleSummary)
                .contains("분포: HOT")
                .contains("행사 ID: " + result.eventId())
                .contains("회차 ID: " + result.scheduleId())
                .contains("사전 CONFIRMED 예약 수: 48")
                .contains("HOT 가용 좌석 목록 (총 10석):");

        Path manifestPath = tempDir.resolve("nested/bench-hot-manifest.json");
        summaryFormatter.writeJsonManifest(result, manifestPath);

        assertThat(Files.exists(manifestPath)).isTrue();
        BenchSeedResult restored = objectMapper.readValue(Files.readAllBytes(manifestPath), BenchSeedResult.class);
        assertThat(restored.distribution()).isEqualTo(BenchDistribution.HOT);
        assertThat(restored.eventId()).isEqualTo(result.eventId());
        assertThat(restored.scheduleId()).isEqualTo(result.scheduleId());
        assertThat(restored.soldSeats()).isEqualTo(190);
        assertThat(restored.hotAvailableSeats()).hasSize(10);
    }

    private void assertSpreadResultAndCleanup(BenchSeedResult previousHot, BenchSeedResult spreadResult) {
        assertThat(spreadResult.distribution()).isEqualTo(BenchDistribution.SPREAD);
        assertThat(spreadResult.buyerCount()).isEqualTo(30);
        assertThat(spreadResult.soldHolderMemberId()).isNull();
        assertThat(spreadResult.totalSeats()).isEqualTo(120);
        assertThat(spreadResult.availableSeats()).isEqualTo(120);
        assertThat(spreadResult.heldSeats()).isZero();
        assertThat(spreadResult.soldSeats()).isZero();
        assertThat(spreadResult.confirmedReservationCount()).isZero();
        assertThat(spreadResult.hotAvailableSeats()).isEmpty();
        assertThat(spreadResult.gradeSummaries())
                .extracting(GradeSeatSummary::totalSeats)
                .containsExactly(30, 30, 30, 30);
        assertThat(spreadResult.gradeSummaries())
                .extracting(GradeSeatSummary::availableSeats)
                .containsExactly(30, 30, 30, 30);

        Integer oldEventCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM events WHERE id = ?", Integer.class, previousHot.eventId());
        Integer oldSoldHolderCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE id = ?", Integer.class, previousHot.soldHolderMemberId());
        Integer benchEventCount =
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events WHERE title LIKE '[BENCH] %'", Integer.class);
        Integer benchMemberCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE provider_id LIKE 'bench-%'", Integer.class);
        Integer benchReservationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM reservations WHERE schedule_id IN (?, ?)",
                Integer.class,
                previousHot.scheduleId(),
                spreadResult.scheduleId());

        assertThat(oldEventCount).isZero();
        assertThat(oldSoldHolderCount).isZero();
        assertThat(benchEventCount).isEqualTo(1);
        assertThat(benchMemberCount).isEqualTo(31);
        assertThat(benchReservationCount).isZero();

        String consoleSummary = summaryFormatter.formatConsoleSummary(spreadResult);
        assertThat(consoleSummary)
                .contains("분포: SPREAD")
                .contains("전체 좌석: 120 (AVAILABLE: 120, HELD: 0, SOLD: 0)")
                .doesNotContain("HOT 가용 좌석 목록");
    }

    private NonBenchIds insertNonBenchFixture() {
        Timestamp now = Timestamp.from(clock.instant());
        Timestamp salesOpenAt = Timestamp.from(clock.instant().minus(Duration.ofHours(1)));
        Timestamp salesCloseAt = Timestamp.from(clock.instant().plus(Duration.ofDays(10)));
        Timestamp performanceAt = Timestamp.from(clock.instant().plus(Duration.ofDays(11)));

        Long memberId = jdbcTemplate.queryForObject("""
                INSERT INTO members (provider, provider_id, email, name, role, status, version, created_at, updated_at)
                VALUES ('GOOGLE', 'normal-user-u8', 'normal@tiggle.test', '일반 사용자', 'ORGANIZER', 'ACTIVE', 0, ?, ?)
                RETURNING id
                """, Long.class, now, now);
        Long eventId = jdbcTemplate.queryForObject("""
                INSERT INTO events (organizer_id, title, description, venue, category, version, created_at, updated_at)
                VALUES (?, '일반 개발용 콘서트', '보존 확인용 행사입니다.', '일반 홀', 'CONCERT', 0, ?, ?)
                RETURNING id
                """, Long.class, memberId, now, now);
        Long scheduleId = jdbcTemplate.queryForObject(
                """
                INSERT INTO event_schedules (
                    event_id, performance_at, sales_open_at, sales_close_at, status, version, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, 'OPEN', 0, ?, ?)
                RETURNING id
                """, Long.class, eventId, performanceAt, salesOpenAt, salesCloseAt, now, now);
        Long gradeId = jdbcTemplate.queryForObject("""
                INSERT INTO seat_grades (schedule_id, name, price, created_at, updated_at)
                VALUES (?, 'R', 100000, ?, ?)
                RETURNING id
                """, Long.class, scheduleId, now, now);
        Long seatId = jdbcTemplate.queryForObject("""
                INSERT INTO seats (
                    schedule_id, seat_grade_id, section, row_label, seat_number, status, version, created_at, updated_at
                )
                VALUES (?, ?, 'A', 'R01', 'S001', 'HELD', 0, ?, ?)
                RETURNING id
                """, Long.class, scheduleId, gradeId, now, now);
        Long reservationId = jdbcTemplate.queryForObject(
                """
                INSERT INTO reservations (
                    member_id, schedule_id, status, total_amount, expires_at, version, created_at, updated_at
                )
                VALUES (?, ?, 'PENDING', 100000, ?, 0, ?, ?)
                RETURNING id
                """,
                Long.class,
                memberId,
                scheduleId,
                Timestamp.from(clock.instant().plus(Duration.ofMinutes(5))),
                now,
                now);
        jdbcTemplate.update("""
                INSERT INTO reservation_seats (
                    reservation_id, seat_id, section, row_label, seat_number, seat_grade_name, price,
                    created_at, updated_at
                )
                VALUES (?, ?, 'A', 'R01', 'S001', 'R', 100000, ?, ?)
                """, reservationId, seatId, now, now);

        return new NonBenchIds(memberId, eventId, scheduleId, gradeId, seatId, reservationId);
    }

    private void assertNonBenchFixtureIntact(NonBenchIds ids) {
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM members WHERE id = ?", Integer.class, ids.memberId()))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM events WHERE id = ?", Integer.class, ids.eventId()))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM seats WHERE id = ?", Integer.class, ids.seatId()))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM reservations WHERE id = ?", Integer.class, ids.reservationId()))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM reservation_seats WHERE reservation_id = ?",
                        Integer.class,
                        ids.reservationId()))
                .isEqualTo(1);
    }

    private void deleteNonBenchFixture(NonBenchIds ids) {
        jdbcTemplate.update("DELETE FROM reservation_seats WHERE reservation_id = ?", ids.reservationId());
        jdbcTemplate.update("DELETE FROM reservations WHERE id = ?", ids.reservationId());
        jdbcTemplate.update("DELETE FROM seats WHERE id = ?", ids.seatId());
        jdbcTemplate.update("DELETE FROM seat_grades WHERE id = ?", ids.gradeId());
        jdbcTemplate.update("DELETE FROM event_schedules WHERE id = ?", ids.scheduleId());
        jdbcTemplate.update("DELETE FROM events WHERE id = ?", ids.eventId());
        jdbcTemplate.update("DELETE FROM members WHERE id = ?", ids.memberId());
    }

    private CrossEventReservationIds insertBenchMemberReservationOnNonBenchSchedule(NonBenchIds nonBench) {
        Timestamp now = Timestamp.from(clock.instant());
        Long benchMemberId = jdbcTemplate.queryForObject("""
                INSERT INTO members (provider, provider_id, email, name, role, status, version, created_at, updated_at)
                VALUES ('GOOGLE', 'bench-cross-buyer', 'bench-cross@tiggle.test', '교차 예약 회원', 'BUYER', 'ACTIVE', 0, ?, ?)
                RETURNING id
                """, Long.class, now, now);
        Long seatId = jdbcTemplate.queryForObject("""
                INSERT INTO seats (
                    schedule_id, seat_grade_id, section, row_label, seat_number, status, version, created_at, updated_at
                )
                VALUES (?, ?, 'A', 'R01', 'S002', 'HELD', 0, ?, ?)
                RETURNING id
                """, Long.class, nonBench.scheduleId(), nonBench.gradeId(), now, now);
        Long reservationId = jdbcTemplate.queryForObject(
                """
                INSERT INTO reservations (
                    member_id, schedule_id, status, total_amount, expires_at, version, created_at, updated_at
                )
                VALUES (?, ?, 'PENDING', 100000, ?, 0, ?, ?)
                RETURNING id
                """,
                Long.class,
                benchMemberId,
                nonBench.scheduleId(),
                Timestamp.from(clock.instant().plus(Duration.ofMinutes(5))),
                now,
                now);
        jdbcTemplate.update("""
                INSERT INTO reservation_seats (
                    reservation_id, seat_id, section, row_label, seat_number, seat_grade_name, price,
                    created_at, updated_at
                )
                VALUES (?, ?, 'A', 'R01', 'S002', 'R', 100000, ?, ?)
                """, reservationId, seatId, now, now);
        return new CrossEventReservationIds(benchMemberId, seatId, reservationId);
    }

    private void deleteCrossEventReservation(CrossEventReservationIds ids) {
        jdbcTemplate.update("DELETE FROM reservation_seats WHERE reservation_id = ?", ids.reservationId());
        jdbcTemplate.update("DELETE FROM reservations WHERE id = ?", ids.reservationId());
        jdbcTemplate.update("DELETE FROM seats WHERE id = ?", ids.seatId());
        jdbcTemplate.update("DELETE FROM members WHERE id = ?", ids.benchMemberId());
    }

    private BenchOwnedNonBenchEventIds insertBenchOrganizerNonBenchEvent() {
        Timestamp now = Timestamp.from(clock.instant());
        Long benchOrganizerId = jdbcTemplate.queryForObject("""
                INSERT INTO members (provider, provider_id, email, name, role, status, version, created_at, updated_at)
                VALUES ('GOOGLE', 'bench-cross-organizer', 'bench-cross-org@tiggle.test', '교차 주최자', 'ORGANIZER', 'ACTIVE', 0, ?, ?)
                RETURNING id
                """, Long.class, now, now);
        Long eventId = jdbcTemplate.queryForObject("""
                INSERT INTO events (organizer_id, title, description, venue, category, version, created_at, updated_at)
                VALUES (?, '일반 개발용 수동 콘서트', '벤치마크 계정이 생성한 일반 행사입니다.', '일반 홀', 'CONCERT', 0, ?, ?)
                RETURNING id
                """, Long.class, benchOrganizerId, now, now);
        return new BenchOwnedNonBenchEventIds(benchOrganizerId, eventId);
    }

    private void deleteBenchOrganizerNonBenchEvent(BenchOwnedNonBenchEventIds ids) {
        jdbcTemplate.update("DELETE FROM events WHERE id = ?", ids.eventId());
        jdbcTemplate.update("DELETE FROM members WHERE id = ?", ids.benchOrganizerId());
    }

    private record NonBenchIds(
            Long memberId, Long eventId, Long scheduleId, Long gradeId, Long seatId, Long reservationId) {}

    private record CrossEventReservationIds(Long benchMemberId, Long seatId, Long reservationId) {}

    private record BenchOwnedNonBenchEventIds(Long benchOrganizerId, Long eventId) {}
}
