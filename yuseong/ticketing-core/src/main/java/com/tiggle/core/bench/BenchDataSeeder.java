package com.tiggle.core.bench;

import com.tiggle.core.bench.BenchSeedResult.GradeSeatSummary;
import com.tiggle.core.bench.BenchSeedResult.HotSeatTarget;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 벤치마크 전용 접두어로 이전 데이터를 선별 정리한 뒤 HOT 또는 SPREAD 분포의 측정용 데이터를 배치 생성하는 시더입니다. */
@Slf4j
@Service
@Profile("bench-seed")
@EnableConfigurationProperties(BenchSeedProperties.class)
@RequiredArgsConstructor
public class BenchDataSeeder {

    public static final String BENCH_MEMBER_PREFIX = "bench-";
    public static final String BENCH_EVENT_TITLE_PREFIX = "[BENCH] ";

    private static final String BENCH_MEMBER_LIKE = BENCH_MEMBER_PREFIX + "%";
    private static final String BENCH_EVENT_TITLE_LIKE = BENCH_EVENT_TITLE_PREFIX + "%";

    private static final String SOCIAL_PROVIDER_GOOGLE = "GOOGLE";
    private static final String ORGANIZER_PROVIDER_ID = BENCH_MEMBER_PREFIX + "organizer";
    private static final String SOLD_HOLDER_PROVIDER_ID = BENCH_MEMBER_PREFIX + "sold-holder";
    private static final String BUYER_PROVIDER_PREFIX = BENCH_MEMBER_PREFIX + "buyer-";
    private static final String EVENT_CATEGORY_CONCERT = "CONCERT";
    private static final String SCHEDULE_STATUS_OPEN = "OPEN";
    private static final String SEAT_STATUS_AVAILABLE = "AVAILABLE";
    private static final String SEAT_STATUS_SOLD = "SOLD";
    private static final String RESERVATION_STATUS_CONFIRMED = "CONFIRMED";
    private static final int MAX_SEATS_PER_CONFIRMED_RESERVATION = 4;
    private static final int SEATS_PER_ROW = 25;

    private static final List<GradeSpec> GRADE_SPECS = List.of(
            new GradeSpec("VIP", 150_000, "A"),
            new GradeSpec("R", 120_000, "B"),
            new GradeSpec("S", 90_000, "C"),
            new GradeSpec("A", 60_000, "D"));

    private final JdbcTemplate jdbcTemplate;
    private final BenchSeedProperties defaultProperties;
    private final Clock clock;

    /** 기본 프로퍼티 설정으로 벤치마크 데이터를 재생성합니다. */
    @Transactional
    public BenchSeedResult seed() {
        return seed(defaultProperties);
    }

    /** 지정된 프로퍼티 설정으로 기존 벤치마크 데이터를 정리하고 새 데이터를 원자적으로 재생성합니다. */
    @Transactional
    public BenchSeedResult seed(BenchSeedProperties properties) {
        Objects.requireNonNull(properties, "properties must not be null");
        long startedAtNanos = System.nanoTime();
        Instant now = clock.instant();
        Timestamp nowTimestamp = Timestamp.from(now);

        log.info(
                "벤치마크 데이터 시딩을 시작합니다. distribution={}, buyerCount={}, totalSeats={}, hotAvailableSeats={}",
                properties.distribution(),
                properties.buyerCount(),
                properties.totalSeats(),
                properties.hotAvailableSeats());

        deleteExistingBenchData();

        long organizerId = insertSingleMember(
                ORGANIZER_PROVIDER_ID, "bench-organizer@tiggle.test", "벤치마크 주최자", "ORGANIZER", nowTimestamp);
        Long soldHolderId = properties.distribution() == BenchDistribution.HOT
                ? insertSingleMember(
                        SOLD_HOLDER_PROVIDER_ID, "bench-sold-holder@tiggle.test", "벤치마크 사전예약자", "BUYER", nowTimestamp)
                : null;
        BuyerIdRange buyerIdRange = insertBuyers(properties.buyerCount(), properties.batchSize(), nowTimestamp);

        long eventId = insertBenchEvent(organizerId, properties.distribution(), nowTimestamp);
        long scheduleId = insertOpenSchedule(eventId, now, nowTimestamp);
        List<CreatedGrade> createdGrades = insertSeatGrades(scheduleId, nowTimestamp);
        List<SeatSeedRow> plannedSeats = planSeats(properties, createdGrades);
        insertSeats(scheduleId, plannedSeats, properties.batchSize(), nowTimestamp);

        SeatReadResult seatReadResult = readSeededSeats(scheduleId, createdGrades, properties.distribution());
        int confirmedReservationCount = 0;
        if (properties.distribution() == BenchDistribution.HOT) {
            long requiredSoldHolderId = Objects.requireNonNull(soldHolderId, "soldHolderId must not be null");
            confirmedReservationCount = insertConfirmedReservations(
                    requiredSoldHolderId, scheduleId, seatReadResult.soldSeats(), properties.batchSize(), now);
        }

        long elapsedMillis =
                Duration.ofNanos(System.nanoTime() - startedAtNanos).toMillis();
        return BenchSeedResult.builder()
                .distribution(properties.distribution())
                .eventId(eventId)
                .scheduleId(scheduleId)
                .buyerCount(properties.buyerCount())
                .firstBuyerId(buyerIdRange.firstId())
                .lastBuyerId(buyerIdRange.lastId())
                .soldHolderMemberId(soldHolderId)
                .totalSeats(properties.totalSeats())
                .availableSeats(seatReadResult.availableSeats())
                .heldSeats(0)
                .soldSeats(seatReadResult.soldSeats().size())
                .confirmedReservationCount(confirmedReservationCount)
                .gradeSummaries(seatReadResult.gradeSummaries())
                .hotAvailableSeats(
                        properties.distribution() == BenchDistribution.HOT ? seatReadResult.hotTargets() : List.of())
                .elapsedMillis(elapsedMillis)
                .build();
    }

    /** 로컬 개발 데이터를 보호하기 위해 비벤치마크 참조를 먼저 차단한 뒤 벤치마크 접두어 데이터만 외래 키의 역순으로 삭제합니다. */
    private void deleteExistingBenchData() {
        validateNoNonBenchReferences();

        String targetEventIds = "SELECT id FROM events WHERE title LIKE ?";
        String targetScheduleIds = "SELECT id FROM event_schedules WHERE event_id IN (" + targetEventIds + ")";
        String targetReservationIds = "SELECT id FROM reservations WHERE schedule_id IN (" + targetScheduleIds + ")";

        jdbcTemplate.update(
                "DELETE FROM reservation_seats WHERE reservation_id IN (" + targetReservationIds + ")",
                BENCH_EVENT_TITLE_LIKE);
        jdbcTemplate.update(
                "DELETE FROM reservations WHERE schedule_id IN (" + targetScheduleIds + ")", BENCH_EVENT_TITLE_LIKE);
        jdbcTemplate.update(
                "DELETE FROM seats WHERE schedule_id IN (" + targetScheduleIds + ")", BENCH_EVENT_TITLE_LIKE);
        jdbcTemplate.update(
                "DELETE FROM seat_grades WHERE schedule_id IN (" + targetScheduleIds + ")", BENCH_EVENT_TITLE_LIKE);
        jdbcTemplate.update(
                "DELETE FROM event_images WHERE event_id IN (" + targetEventIds + ")", BENCH_EVENT_TITLE_LIKE);
        jdbcTemplate.update(
                "DELETE FROM event_schedules WHERE event_id IN (" + targetEventIds + ")", BENCH_EVENT_TITLE_LIKE);
        jdbcTemplate.update("DELETE FROM events WHERE title LIKE ?", BENCH_EVENT_TITLE_LIKE);
        jdbcTemplate.update("DELETE FROM members WHERE provider_id LIKE ?", BENCH_MEMBER_LIKE);
    }

    /** 일반 행사와 좌석의 고아 데이터 생성을 막기 위해 벤치마크 회원이 일반 행사에 연결된 예약이나 행사를 보유했는지 사전에 검사합니다. */
    private void validateNoNonBenchReferences() {
        Integer crossEventReservationCount =
                jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM reservations r
                WHERE r.member_id IN (SELECT id FROM members WHERE provider_id LIKE ?)
                  AND NOT EXISTS (
                      SELECT 1
                      FROM event_schedules es
                      JOIN events e ON e.id = es.event_id
                      WHERE es.id = r.schedule_id
                        AND e.title LIKE ?
                  )
                """, Integer.class, BENCH_MEMBER_LIKE, BENCH_EVENT_TITLE_LIKE);
        if (crossEventReservationCount != null && crossEventReservationCount > 0) {
            throw new IllegalStateException(
                    "벤치마크 회원이 일반 행사에 보유한 예약이 " + crossEventReservationCount + "건 존재하여 시딩을 중단합니다.");
        }

        Integer nonBenchOwnedEventCount =
                jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM events e
                WHERE e.organizer_id IN (SELECT id FROM members WHERE provider_id LIKE ?)
                  AND e.title NOT LIKE ?
                """, Integer.class, BENCH_MEMBER_LIKE, BENCH_EVENT_TITLE_LIKE);
        if (nonBenchOwnedEventCount != null && nonBenchOwnedEventCount > 0) {
            throw new IllegalStateException(
                    "벤치마크 회원이 주최자로 소유한 일반 행사가 " + nonBenchOwnedEventCount + "건 존재하여 시딩을 중단합니다.");
        }
    }

    private long insertSingleMember(String providerId, String email, String name, String role, Timestamp nowTimestamp) {
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO members (provider, provider_id, email, name, role, status, version, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', 0, ?, ?)
                RETURNING id
                """, Long.class, SOCIAL_PROVIDER_GOOGLE, providerId, email, name, role, nowTimestamp, nowTimestamp);
        return Objects.requireNonNull(id, "inserted member id must not be null");
    }

    /** 배치 청크 사이에 동시 회원 가입이 끼어들어도 연속된 구매자 ID 범위를 유지하기 위해 시퀀스 ID를 미리 할당해 삽입합니다. */
    private BuyerIdRange insertBuyers(int buyerCount, int batchSize, Timestamp nowTimestamp) {
        List<Long> buyerIds = jdbcTemplate.queryForList(
                "SELECT nextval(pg_get_serial_sequence('members', 'id')) FROM generate_series(1, ?)",
                Long.class,
                buyerCount);
        BuyerIdRange buyerIdRange = validateContiguousBuyerIds(buyerIds, buyerCount);

        String sql = """
                INSERT INTO members (
                    id, provider, provider_id, email, name, role, status, version, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, 'BUYER', 'ACTIVE', 0, ?, ?)
                """;
        for (int start = 0; start < buyerCount; start += batchSize) {
            int chunkStart = start;
            int chunkSize = Math.min(batchSize, buyerCount - start);
            jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    int index = chunkStart + i;
                    int number = index + 1;
                    String suffix = String.format("%06d", number);
                    ps.setLong(1, buyerIds.get(index));
                    ps.setString(2, SOCIAL_PROVIDER_GOOGLE);
                    ps.setString(3, BUYER_PROVIDER_PREFIX + suffix);
                    ps.setString(4, "bench-buyer-" + suffix + "@tiggle.test");
                    ps.setString(5, "벤치마크 구매자 " + suffix);
                    ps.setTimestamp(6, nowTimestamp);
                    ps.setTimestamp(7, nowTimestamp);
                }

                @Override
                public int getBatchSize() {
                    return chunkSize;
                }
            });
        }

        return buyerIdRange;
    }

    /** 매니페스트에 비연속 구매자 ID 범위가 기록되지 않도록 사전 할당된 ID 목록의 개수와 연속성을 검증합니다. */
    private static BuyerIdRange validateContiguousBuyerIds(List<Long> buyerIds, int buyerCount) {
        if (buyerIds.size() != buyerCount) {
            throw new IllegalStateException("사전 할당된 벤치마크 구매자 ID의 개수가 요청한 구매자 수와 일치하지 않습니다. expected=" + buyerCount
                    + ", actual=" + buyerIds.size());
        }
        long firstId = Objects.requireNonNull(buyerIds.getFirst(), "buyer id must not be null");
        for (int i = 0; i < buyerCount; i++) {
            Long id = buyerIds.get(i);
            long expectedId = firstId + i;
            if (id == null || id != expectedId) {
                throw new IllegalStateException("사전 할당된 벤치마크 구매자 ID가 연속되지 않아 시딩을 중단합니다. firstId=" + firstId
                        + ", expectedId=" + expectedId + ", actualId=" + id);
            }
        }
        return new BuyerIdRange(firstId, buyerIds.getLast());
    }

    private long insertBenchEvent(long organizerId, BenchDistribution distribution, Timestamp nowTimestamp) {
        String title = BENCH_EVENT_TITLE_PREFIX + "성능 측정용 콘서트 (" + distribution.name() + ")";
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO events (organizer_id, title, description, venue, category, version, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 0, ?, ?)
                RETURNING id
                """,
                Long.class,
                organizerId,
                title,
                "동시성 제어 및 부하 측정을 위해 시더가 생성한 측정용 행사입니다.",
                "티글 아레나 메인홀",
                EVENT_CATEGORY_CONCERT,
                nowTimestamp,
                nowTimestamp);
        return Objects.requireNonNull(id, "inserted event id must not be null");
    }

    private long insertOpenSchedule(long eventId, Instant now, Timestamp nowTimestamp) {
        // 기존 회차 엔티티의 예매 오픈 시각과 마감 시각, 공연 시각 순서 제약을 충족하면서 즉시 예매가 가능하도록 OPEN 상태로 삽입합니다.
        Timestamp salesOpenAt = Timestamp.from(now.minus(Duration.ofHours(1)));
        Timestamp salesCloseAt = Timestamp.from(now.plus(Duration.ofDays(30)));
        Timestamp performanceAt = Timestamp.from(now.plus(Duration.ofDays(31)));
        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO event_schedules (
                    event_id, performance_at, sales_open_at, sales_close_at, status, version, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, 0, ?, ?)
                RETURNING id
                """,
                Long.class,
                eventId,
                performanceAt,
                salesOpenAt,
                salesCloseAt,
                SCHEDULE_STATUS_OPEN,
                nowTimestamp,
                nowTimestamp);
        return Objects.requireNonNull(id, "inserted schedule id must not be null");
    }

    private List<CreatedGrade> insertSeatGrades(long scheduleId, Timestamp nowTimestamp) {
        List<CreatedGrade> result = new ArrayList<>(GRADE_SPECS.size());
        for (GradeSpec spec : GRADE_SPECS) {
            Long id = jdbcTemplate.queryForObject(
                    """
                    INSERT INTO seat_grades (schedule_id, name, price, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    RETURNING id
                    """, Long.class, scheduleId, spec.name(), spec.price(), nowTimestamp, nowTimestamp);
            result.add(new CreatedGrade(
                    Objects.requireNonNull(id, "inserted seat grade id must not be null"),
                    spec.name(),
                    spec.price(),
                    spec.section()));
        }
        return result;
    }

    /** 좌석 좌표를 0으로 패딩해 EVT-03 사전순 정렬과 물리 배치 순서가 일치하도록 좌석 목록을 계획합니다. */
    private List<SeatSeedRow> planSeats(BenchSeedProperties properties, List<CreatedGrade> grades) {
        int gradeCount = grades.size();
        int basePerGrade = properties.totalSeats() / gradeCount;
        int remainder = properties.totalSeats() % gradeCount;
        int maxSeatsInGrade = basePerGrade + (remainder > 0 ? 1 : 0);
        int maxRows = Math.max(1, (maxSeatsInGrade + SEATS_PER_ROW - 1) / SEATS_PER_ROW);
        String rowFormat = "R%0" + Math.max(2, digitCount(maxRows)) + "d";
        String seatFormat = "S%0" + Math.max(3, digitCount(SEATS_PER_ROW)) + "d";

        List<SeatSeedRow> seats = new ArrayList<>(properties.totalSeats());
        int globalIndex = 0;
        for (int gradeIndex = 0; gradeIndex < gradeCount; gradeIndex++) {
            CreatedGrade grade = grades.get(gradeIndex);
            int seatsInGrade = basePerGrade + (gradeIndex < remainder ? 1 : 0);
            for (int i = 0; i < seatsInGrade; i++) {
                int row = (i / SEATS_PER_ROW) + 1;
                int seatNumber = (i % SEATS_PER_ROW) + 1;
                boolean available = properties.distribution() == BenchDistribution.SPREAD
                        || globalIndex < properties.hotAvailableSeats();
                seats.add(SeatSeedRow.builder()
                        .seatGradeId(grade.id())
                        .section(grade.section())
                        .rowLabel(String.format(rowFormat, row))
                        .seatNumber(String.format(seatFormat, seatNumber))
                        .status(available ? SEAT_STATUS_AVAILABLE : SEAT_STATUS_SOLD)
                        .build());
                globalIndex++;
            }
        }
        return seats;
    }

    private void insertSeats(long scheduleId, List<SeatSeedRow> seats, int batchSize, Timestamp nowTimestamp) {
        String sql = """
                INSERT INTO seats (
                    schedule_id, seat_grade_id, section, row_label, seat_number, status, version, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?)
                """;
        for (int start = 0; start < seats.size(); start += batchSize) {
            List<SeatSeedRow> chunk = seats.subList(start, Math.min(start + batchSize, seats.size()));
            jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    SeatSeedRow seat = chunk.get(i);
                    ps.setLong(1, scheduleId);
                    ps.setLong(2, seat.seatGradeId());
                    ps.setString(3, seat.section());
                    ps.setString(4, seat.rowLabel());
                    ps.setString(5, seat.seatNumber());
                    ps.setString(6, seat.status());
                    ps.setTimestamp(7, nowTimestamp);
                    ps.setTimestamp(8, nowTimestamp);
                }

                @Override
                public int getBatchSize() {
                    return chunk.size();
                }
            });
        }
    }

    private SeatReadResult readSeededSeats(long scheduleId, List<CreatedGrade> grades, BenchDistribution distribution) {
        Map<Long, CreatedGrade> gradeById = new LinkedHashMap<>();
        Map<Long, GradeCounter> counters = new LinkedHashMap<>();
        for (CreatedGrade grade : grades) {
            gradeById.put(grade.id(), grade);
            counters.put(grade.id(), new GradeCounter());
        }

        List<PersistedSeat> soldSeats = new ArrayList<>();
        boolean collectHotTargets = distribution == BenchDistribution.HOT;
        List<HotSeatTarget> hotTargets = collectHotTargets ? new ArrayList<>() : List.of();
        int[] availableCount = {0};

        jdbcTemplate.query(
                """
                SELECT id, seat_grade_id, section, row_label, seat_number, status
                FROM seats
                WHERE schedule_id = ?
                ORDER BY section ASC, row_label ASC, seat_number ASC
                """,
                rs -> {
                    long seatId = rs.getLong("id");
                    long gradeId = rs.getLong("seat_grade_id");
                    String section = rs.getString("section");
                    String rowLabel = rs.getString("row_label");
                    String seatNumber = rs.getString("seat_number");
                    String status = rs.getString("status");
                    CreatedGrade grade = gradeById.get(gradeId);
                    GradeCounter counter = counters.get(gradeId);
                    counter.total++;
                    if (SEAT_STATUS_AVAILABLE.equals(status)) {
                        counter.available++;
                        availableCount[0]++;
                        // SPREAD 분포에서는 핫 좌석 목록을 사용하지 않으므로 불필요한 객체 적재를 피합니다.
                        if (collectHotTargets) {
                            hotTargets.add(HotSeatTarget.builder()
                                    .seatId(seatId)
                                    .section(section)
                                    .rowLabel(rowLabel)
                                    .seatNumber(seatNumber)
                                    .gradeName(grade.name())
                                    .price(grade.price())
                                    .build());
                        }
                    } else if (SEAT_STATUS_SOLD.equals(status)) {
                        counter.sold++;
                        soldSeats.add(PersistedSeat.builder()
                                .id(seatId)
                                .section(section)
                                .rowLabel(rowLabel)
                                .seatNumber(seatNumber)
                                .gradeName(grade.name())
                                .price(grade.price())
                                .build());
                    }
                },
                scheduleId);

        List<GradeSeatSummary> summaries = grades.stream()
                .map(grade -> {
                    GradeCounter counter = counters.get(grade.id());
                    return GradeSeatSummary.builder()
                            .gradeId(grade.id())
                            .name(grade.name())
                            .price(grade.price())
                            .section(grade.section())
                            .totalSeats(counter.total)
                            .availableSeats(counter.available)
                            .soldSeats(counter.sold)
                            .build();
                })
                .toList();

        return new SeatReadResult(availableCount[0], soldSeats, hotTargets, summaries);
    }

    /** 사전 점유 좌석과 예약 이력 간의 등식 불변식을 맞추기 위해 시퀀스 ID를 미리 할당해 CONFIRMED 예약을 배치 삽입합니다. */
    private int insertConfirmedReservations(
            long soldHolderId, long scheduleId, List<PersistedSeat> soldSeats, int batchSize, Instant now) {
        if (soldSeats.isEmpty()) {
            return 0;
        }
        int reservationCount =
                (soldSeats.size() + MAX_SEATS_PER_CONFIRMED_RESERVATION - 1) / MAX_SEATS_PER_CONFIRMED_RESERVATION;
        List<Long> reservationIds = jdbcTemplate.queryForList(
                "SELECT nextval(pg_get_serial_sequence('reservations', 'id')) FROM generate_series(1, ?)",
                Long.class,
                reservationCount);

        // 기본 선점 유지 시간인 5분 정책과 논리적 전이 순서(created_at <= confirmed_at < expires_at)를 맞추기 위해 시각을 분리합니다.
        ReservationTimestamps timestamps = new ReservationTimestamps(
                Timestamp.from(now.minus(Duration.ofMinutes(10))),
                Timestamp.from(now.minus(Duration.ofMinutes(9))),
                Timestamp.from(now.minus(Duration.ofMinutes(5))));

        List<ReservationSeedRow> reservationRows = new ArrayList<>(reservationCount);
        List<ReservationSeatSeedRow> reservationSeatRows = new ArrayList<>(soldSeats.size());
        for (int i = 0; i < reservationCount; i++) {
            int start = i * MAX_SEATS_PER_CONFIRMED_RESERVATION;
            int end = Math.min(start + MAX_SEATS_PER_CONFIRMED_RESERVATION, soldSeats.size());
            long reservationId = reservationIds.get(i);
            long totalAmount = 0L;
            for (int seatIndex = start; seatIndex < end; seatIndex++) {
                PersistedSeat seat = soldSeats.get(seatIndex);
                totalAmount += seat.price();
                reservationSeatRows.add(new ReservationSeatSeedRow(reservationId, seat));
            }
            reservationRows.add(new ReservationSeedRow(reservationId, totalAmount));
        }

        batchInsertReservations(soldHolderId, scheduleId, reservationRows, batchSize, timestamps);
        batchInsertReservationSeats(reservationSeatRows, batchSize, timestamps.createdAt());
        return reservationCount;
    }

    private void batchInsertReservations(
            long soldHolderId,
            long scheduleId,
            List<ReservationSeedRow> rows,
            int batchSize,
            ReservationTimestamps timestamps) {
        String sql = """
                INSERT INTO reservations (
                    id, member_id, schedule_id, status, total_amount, expires_at, confirmed_at,
                    version, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                """;
        for (int start = 0; start < rows.size(); start += batchSize) {
            List<ReservationSeedRow> chunk = rows.subList(start, Math.min(start + batchSize, rows.size()));
            jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    ReservationSeedRow row = chunk.get(i);
                    ps.setLong(1, row.id());
                    ps.setLong(2, soldHolderId);
                    ps.setLong(3, scheduleId);
                    ps.setString(4, RESERVATION_STATUS_CONFIRMED);
                    ps.setLong(5, row.totalAmount());
                    ps.setTimestamp(6, timestamps.expiresAt());
                    ps.setTimestamp(7, timestamps.confirmedAt());
                    ps.setTimestamp(8, timestamps.createdAt());
                    ps.setTimestamp(9, timestamps.confirmedAt());
                }

                @Override
                public int getBatchSize() {
                    return chunk.size();
                }
            });
        }
    }

    private void batchInsertReservationSeats(List<ReservationSeatSeedRow> rows, int batchSize, Timestamp nowTimestamp) {
        String sql = """
                INSERT INTO reservation_seats (
                    reservation_id, seat_id, section, row_label, seat_number, seat_grade_name, price,
                    created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        for (int start = 0; start < rows.size(); start += batchSize) {
            List<ReservationSeatSeedRow> chunk = rows.subList(start, Math.min(start + batchSize, rows.size()));
            jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    ReservationSeatSeedRow row = chunk.get(i);
                    PersistedSeat seat = row.seat();
                    ps.setLong(1, row.reservationId());
                    ps.setLong(2, seat.id());
                    ps.setString(3, seat.section());
                    ps.setString(4, seat.rowLabel());
                    ps.setString(5, seat.seatNumber());
                    ps.setString(6, seat.gradeName());
                    ps.setInt(7, seat.price());
                    ps.setTimestamp(8, nowTimestamp);
                    ps.setTimestamp(9, nowTimestamp);
                }

                @Override
                public int getBatchSize() {
                    return chunk.size();
                }
            });
        }
    }

    private static int digitCount(int value) {
        return String.valueOf(value).length();
    }

    private record GradeSpec(String name, int price, String section) {}

    private record CreatedGrade(long id, String name, int price, String section) {}

    private record BuyerIdRange(long firstId, long lastId) {}

    @Builder
    private record SeatSeedRow(long seatGradeId, String section, String rowLabel, String seatNumber, String status) {}

    @Builder
    private record PersistedSeat(
            long id, String section, String rowLabel, String seatNumber, String gradeName, int price) {}

    private record ReservationSeedRow(long id, long totalAmount) {}

    private record ReservationTimestamps(Timestamp createdAt, Timestamp confirmedAt, Timestamp expiresAt) {}

    private record ReservationSeatSeedRow(long reservationId, PersistedSeat seat) {}

    private record SeatReadResult(
            int availableSeats,
            List<PersistedSeat> soldSeats,
            List<HotSeatTarget> hotTargets,
            List<GradeSeatSummary> gradeSummaries) {}

    private static final class GradeCounter {
        private int total;
        private int available;
        private int sold;
    }
}
