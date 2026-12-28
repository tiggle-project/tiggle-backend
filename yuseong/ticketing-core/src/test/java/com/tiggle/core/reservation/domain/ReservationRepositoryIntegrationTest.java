package com.tiggle.core.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import com.tiggle.core.TestcontainersConfiguration;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ReservationRepositoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plusSeconds(300);

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void tearDown() {
        jdbcTemplate.execute("DELETE FROM reservation_seats");
        reservationRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("Flyway V7 테이블에 예약과 좌석 스냅샷을 원자적으로 저장하고 findWithSeatsById로 조회할 수 있다")
    void savesReservationWithSeatSnapshotsAndQueriesWithFindWithSeatsById() {
        Reservation saved = reservationRepository.saveAndFlush(Reservation.builder()
                .memberId(100L)
                .scheduleId(200L)
                .seatSnapshots(List.of(
                        createSnapshot(1001L, "A", "1", "1", "VIP", 150_000),
                        createSnapshot(1002L, "A", "1", "2", "R", 120_000)))
                .now(NOW)
                .expiresAt(EXPIRES_AT)
                .build());

        Reservation found =
                reservationRepository.findWithSeatsById(saved.getId()).orElseThrow();

        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getMemberId()).isEqualTo(100L);
        assertThat(found.getScheduleId()).isEqualTo(200L);
        assertThat(found.getStatus()).isEqualTo(ReservationStatus.PENDING);
        assertThat(found.getTotalAmount()).isEqualTo(270_000L);
        assertThat(found.getExpiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(found.getVersion()).isEqualTo(0L);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
        assertThat(found.getSeats())
                .extracting(
                        ReservationSeat::getSeatId,
                        ReservationSeat::getSection,
                        ReservationSeat::getRowLabel,
                        ReservationSeat::getSeatNumber,
                        ReservationSeat::getSeatGradeName,
                        ReservationSeat::getPrice)
                .containsExactly(
                        tuple(1001L, "A", "1", "1", "VIP", 150_000), tuple(1002L, "A", "1", "2", "R", 120_000));
    }

    @Test
    @DisplayName("상태 전이 후 저장하면 각 전이 시각과 낙관적 락 version이 함께 갱신된다")
    void updatesTransitionTimestampsAndVersionOnStatusChange() {
        Reservation toCancel = saveSingleSeatReservation(100L, 200L, 1001L);
        Instant cancelTime = NOW.plusSeconds(30);
        toCancel.cancel(cancelTime);
        Reservation canceled = reservationRepository.saveAndFlush(toCancel);

        assertThat(canceled.getStatus()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(canceled.getCanceledAt()).isEqualTo(cancelTime);
        assertThat(canceled.getVersion()).isEqualTo(1L);

        Reservation toConfirm = saveSingleSeatReservation(101L, 200L, 1002L);
        Instant confirmTime = NOW.plusSeconds(60);
        toConfirm.confirm(confirmTime);
        Reservation confirmed = reservationRepository.saveAndFlush(toConfirm);

        assertThat(confirmed.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(confirmed.getConfirmedAt()).isEqualTo(confirmTime);
        assertThat(confirmed.getVersion()).isEqualTo(1L);

        Reservation toExpire = saveSingleSeatReservation(102L, 200L, 1003L);
        toExpire.expire(EXPIRES_AT);
        Reservation expired = reservationRepository.saveAndFlush(toExpire);

        assertThat(expired.getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(EXPIRES_AT);
        assertThat(expired.getVersion()).isEqualTo(1L);
    }

    @Test
    @DisplayName("취소된 예약에 포함되었던 좌석 식별자도 새로운 예약에서 다시 저장할 수 있다")
    void allowsReusingSeatIdFromCanceledReservationInNewReservation() {
        Reservation first = saveSingleSeatReservation(100L, 200L, 5001L);
        first.cancel(NOW.plusSeconds(30));
        reservationRepository.saveAndFlush(first);

        Reservation second = saveSingleSeatReservation(101L, 200L, 5001L);

        assertThat(second.getId()).isNotEqualTo(first.getId());
        assertThat(reservationRepository
                        .findWithSeatsById(second.getId())
                        .orElseThrow()
                        .getSeats())
                .extracting(ReservationSeat::getSeatId)
                .containsExactly(5001L);
    }

    @Test
    @DisplayName("V7 체크 제약과 예약 내 중복 좌석 유니크 제약과 만료용 부분 인덱스가 정상 적용된다")
    void enforcesV7ConstraintsUniqueSeatAndPendingPartialIndex() {
        Reservation saved = saveSingleSeatReservation(100L, 200L, 7001L);
        Timestamp nowTimestamp = Timestamp.from(NOW);

        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO reservation_seats (
                            reservation_id, seat_id, section, row_label, seat_number,
                            seat_grade_name, price, created_at, updated_at
                        ) VALUES (?, ?, 'A', '1', '1', 'VIP', 150000, ?, ?)
                        """, saved.getId(), 7001L, nowTimestamp, nowTimestamp))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO reservation_seats (
                            reservation_id, seat_id, section, row_label, seat_number,
                            seat_grade_name, price, created_at, updated_at
                        ) VALUES (?, ?, 'A', '1', '2', 'VIP', 0, ?, ?)
                        """, saved.getId(), 7002L, nowTimestamp, nowTimestamp))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO reservations (
                            member_id, schedule_id, status, total_amount, expires_at, created_at, updated_at
                        ) VALUES (100, 200, 'UNKNOWN', 100000, ?, ?, ?)
                        """, Timestamp.from(EXPIRES_AT), nowTimestamp, nowTimestamp))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO reservations (
                            member_id, schedule_id, status, total_amount, expires_at, created_at, updated_at
                        ) VALUES (100, 200, 'PENDING', 0, ?, ?, ?)
                        """, Timestamp.from(EXPIRES_AT), nowTimestamp, nowTimestamp))
                .isInstanceOf(DataIntegrityViolationException.class);

        String partialIndexDef = jdbcTemplate.queryForObject("""
                SELECT indexdef
                FROM pg_indexes
                WHERE schemaname = 'public'
                  AND tablename = 'reservations'
                  AND indexname = 'idx_reservations_pending_expires_at'
                """, String.class);

        assertThat(partialIndexDef).isNotNull().contains("WHERE").contains("PENDING");
    }

    @Test
    @DisplayName("좌표가 섞인 순서로 저장해도 findWithSeatsById로 다시 조회하면 좌표 사전순으로 정렬된다")
    void sortsSeatsLexicographicallyByCoordinateWhenReloaded() {
        Reservation saved = reservationRepository.saveAndFlush(Reservation.builder()
                .memberId(100L)
                .scheduleId(200L)
                .seatSnapshots(List.of(
                        createSnapshot(1003L, "B", "2", "2", "R", 120_000),
                        createSnapshot(1002L, "A", "1", "2", "VIP", 150_000),
                        createSnapshot(1001L, "A", "1", "1", "VIP", 150_000)))
                .now(NOW)
                .expiresAt(EXPIRES_AT)
                .build());
        entityManager.clear();

        Reservation found =
                reservationRepository.findWithSeatsById(saved.getId()).orElseThrow();

        assertThat(found.getSeats())
                .as("API 문서 계약에 따라 DB에서 재조회한 좌석 스냅샷은 좌표 사전순(section, rowLabel, seatNumber)이어야 합니다.")
                .extracting(ReservationSeat::getSection, ReservationSeat::getRowLabel, ReservationSeat::getSeatNumber)
                .containsExactly(tuple("A", "1", "1"), tuple("A", "1", "2"), tuple("B", "2", "2"));
    }

    private Reservation saveSingleSeatReservation(Long memberId, Long scheduleId, Long seatId) {
        return reservationRepository.saveAndFlush(Reservation.builder()
                .memberId(memberId)
                .scheduleId(scheduleId)
                .seatSnapshots(List.of(createSnapshot(seatId, "A", "1", "1", "VIP", 150_000)))
                .now(NOW)
                .expiresAt(EXPIRES_AT)
                .build());
    }

    private ReservationSeatSnapshot createSnapshot(
            Long seatId, String section, String rowLabel, String seatNumber, String seatGradeName, int price) {
        return ReservationSeatSnapshot.builder()
                .seatId(seatId)
                .section(section)
                .rowLabel(rowLabel)
                .seatNumber(seatNumber)
                .seatGradeName(seatGradeName)
                .price(price)
                .build();
    }
}
