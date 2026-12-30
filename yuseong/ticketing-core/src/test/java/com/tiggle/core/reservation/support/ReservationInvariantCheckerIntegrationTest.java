package com.tiggle.core.reservation.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.TestcontainersConfiguration;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventSchedule;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.Seat;
import com.tiggle.core.organizer.domain.SeatGrade;
import com.tiggle.core.organizer.domain.SeatGradeRepository;
import com.tiggle.core.organizer.domain.SeatRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ReservationInvariantCheckerIntegrationTest {

    private static final long ORGANIZER_ID = 100L;
    private static final long BUYER_A_ID = 201L;
    private static final long BUYER_B_ID = 202L;
    private static final int SEAT_PRICE = 120_000;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventScheduleRepository eventScheduleRepository;

    @Autowired
    private SeatGradeRepository seatGradeRepository;

    @Autowired
    private SeatRepository seatRepository;

    private ReservationInvariantChecker invariantChecker;
    private EventSchedule schedule;
    private SeatGrade seatGrade;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM reservation_seats");
        jdbcTemplate.execute("DELETE FROM reservations");
        seatRepository.deleteAllInBatch();
        seatGradeRepository.deleteAllInBatch();
        eventScheduleRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();

        invariantChecker = new ReservationInvariantChecker(jdbcTemplate);

        Event event = eventRepository.save(Event.builder()
                .organizerId(ORGANIZER_ID)
                .title("불변식 검증 테스트 콘서트")
                .description("예약과 좌석의 정합성을 검증하는 행사입니다.")
                .venue("올림픽공원 KSPO DOME")
                .category(EventCategory.CONCERT)
                .build());

        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant pastBase = now.minusSeconds(120);
        EventSchedule createdSchedule = eventScheduleRepository.save(EventSchedule.builder()
                .eventId(event.getId())
                .performanceAt(now.plusSeconds(86400 * 5))
                .salesOpenAt(pastBase.plusSeconds(60))
                .salesCloseAt(now.plusSeconds(86400 * 4))
                .now(pastBase)
                .build());
        createdSchedule.open();
        schedule = eventScheduleRepository.save(createdSchedule);

        seatGrade = seatGradeRepository.save(SeatGrade.builder()
                .scheduleId(schedule.getId())
                .name("VIP")
                .price(SEAT_PRICE)
                .build());
    }

    @Test
    @DisplayName("정상적인 예약(PENDING, CONFIRMED, CANCELED, EXPIRED)과 좌석 상태에서는 3종 불변식이 모두 0건을 반환한다")
    void passesWhenReservationsAndSeatsAreConsistent() {
        Seat unusedAvailableSeat = saveSeat("A", "1", "1");
        Seat releasedAvailableSeat = saveSeat("A", "1", "2");
        Seat heldSeat = saveSeat("A", "1", "3");
        Seat soldSeat = saveSeat("A", "1", "4");

        // 취소와 만료 이력이 남아 있어도 현재 활성 예약과 좌석 상태가 일치하면 정상 데이터로 판정해야 합니다.
        long canceledReservationId = insertReservation(BUYER_A_ID, schedule.getId(), "CANCELED");
        insertReservationSeat(canceledReservationId, releasedAvailableSeat);

        long expiredReservationId = insertReservation(BUYER_B_ID, schedule.getId(), "EXPIRED");
        insertReservationSeat(expiredReservationId, releasedAvailableSeat);

        long pastCanceledOnHeldId = insertReservation(BUYER_B_ID, schedule.getId(), "CANCELED");
        insertReservationSeat(pastCanceledOnHeldId, heldSeat);
        long pendingReservationId = insertReservation(BUYER_A_ID, schedule.getId(), "PENDING");
        insertReservationSeat(pendingReservationId, heldSeat);
        updateSeatStatus(heldSeat.getId(), "HELD");

        long pastExpiredOnSoldId = insertReservation(BUYER_B_ID, schedule.getId(), "EXPIRED");
        insertReservationSeat(pastExpiredOnSoldId, soldSeat);
        long confirmedReservationId = insertReservation(BUYER_A_ID, schedule.getId(), "CONFIRMED");
        insertReservationSeat(confirmedReservationId, soldSeat);
        updateSeatStatus(soldSeat.getId(), "SOLD");

        assertThat(unusedAvailableSeat.getId()).isNotNull();

        Map<String, Long> result = invariantChecker.check();

        assertThat(result)
                .containsEntry(ReservationInvariantChecker.DUPLICATE_ACTIVE_RESERVATION_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ORPHAN_LOCKED_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH, 0L);
        assertThatCode(invariantChecker::assertNoViolations).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("동일 좌석에 활성 예약이 2건 이상 연결되면 1번 불변식의 위반을 탐지하고 단언이 실패한다")
    void detectsDuplicateActiveReservationOnSameSeat() {
        Seat oversoldSeat = saveSeat("A", "2", "1");
        updateSeatStatus(oversoldSeat.getId(), "HELD");

        long firstPendingId = insertReservation(BUYER_A_ID, schedule.getId(), "PENDING");
        insertReservationSeat(firstPendingId, oversoldSeat);

        long secondPendingId = insertReservation(BUYER_B_ID, schedule.getId(), "PENDING");
        insertReservationSeat(secondPendingId, oversoldSeat);

        Map<String, Long> result = invariantChecker.check();

        assertThat(result)
                .containsEntry(ReservationInvariantChecker.DUPLICATE_ACTIVE_RESERVATION_SEAT, 1L)
                .containsEntry(ReservationInvariantChecker.ORPHAN_LOCKED_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH, 0L);
        assertThatThrownBy(invariantChecker::assertNoViolations)
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ReservationInvariantChecker.DUPLICATE_ACTIVE_RESERVATION_SEAT);
    }

    @Test
    @DisplayName("대응하는 활성 예약 없이 HELD나 SOLD 상태로 남은 좌석이 있으면 2번 불변식의 위반을 탐지한다")
    void detectsOrphanHeldAndSoldSeatsWithoutActiveReservation() {
        Seat orphanHeldSeat = saveSeat("A", "3", "1");
        updateSeatStatus(orphanHeldSeat.getId(), "HELD");

        Seat orphanSoldSeat = saveSeat("A", "3", "2");
        updateSeatStatus(orphanSoldSeat.getId(), "SOLD");
        long canceledReservationId = insertReservation(BUYER_A_ID, schedule.getId(), "CANCELED");
        insertReservationSeat(canceledReservationId, orphanSoldSeat);

        Map<String, Long> result = invariantChecker.check();

        assertThat(result)
                .containsEntry(ReservationInvariantChecker.DUPLICATE_ACTIVE_RESERVATION_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ORPHAN_LOCKED_SEAT, 2L)
                .containsEntry(ReservationInvariantChecker.ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH, 0L);
        assertThatThrownBy(invariantChecker::assertNoViolations)
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ReservationInvariantChecker.ORPHAN_LOCKED_SEAT);
    }

    @Test
    @DisplayName("PENDING 예약의 좌석이 AVAILABLE이거나 CONFIRMED 예약의 좌석이 HELD이면 3번 불변식의 위반을 탐지한다")
    void detectsActiveReservationAndSeatStatusMismatch() {
        Seat availableSeatWithPending = saveSeat("A", "4", "1");
        long pendingReservationId = insertReservation(BUYER_A_ID, schedule.getId(), "PENDING");
        insertReservationSeat(pendingReservationId, availableSeatWithPending);

        Seat heldSeatWithConfirmed = saveSeat("A", "4", "2");
        updateSeatStatus(heldSeatWithConfirmed.getId(), "HELD");
        long confirmedReservationId = insertReservation(BUYER_B_ID, schedule.getId(), "CONFIRMED");
        insertReservationSeat(confirmedReservationId, heldSeatWithConfirmed);

        Map<String, Long> result = invariantChecker.check();

        assertThat(result)
                .containsEntry(ReservationInvariantChecker.DUPLICATE_ACTIVE_RESERVATION_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ORPHAN_LOCKED_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH, 2L);
        assertThatThrownBy(invariantChecker::assertNoViolations)
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ReservationInvariantChecker.ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH);
    }

    @Test
    @DisplayName("활성 예약이 존재하지 않는 seat_id를 가리켜도 LEFT JOIN으로 3번 불변식의 위반을 탐지한다")
    void detectsMissingSeatRowForActiveReservation() {
        long missingSeatIdA = 999_001L;
        long missingSeatIdB = 999_002L;

        long pendingReservationId = insertReservation(BUYER_A_ID, schedule.getId(), "PENDING");
        insertReservationSeat(pendingReservationId, missingSeatIdA, "Z", "1", "1");

        long confirmedReservationId = insertReservation(BUYER_B_ID, schedule.getId(), "CONFIRMED");
        insertReservationSeat(confirmedReservationId, missingSeatIdB, "Z", "1", "2");

        Map<String, Long> result = invariantChecker.check();

        assertThat(result)
                .containsEntry(ReservationInvariantChecker.DUPLICATE_ACTIVE_RESERVATION_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ORPHAN_LOCKED_SEAT, 0L)
                .containsEntry(ReservationInvariantChecker.ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH, 2L);
        assertThatThrownBy(invariantChecker::assertNoViolations)
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(ReservationInvariantChecker.ACTIVE_RESERVATION_SEAT_STATUS_MISMATCH);
    }

    private Seat saveSeat(String section, String rowLabel, String seatNumber) {
        return seatRepository.save(Seat.builder()
                .scheduleId(schedule.getId())
                .seatGradeId(seatGrade.getId())
                .section(section)
                .rowLabel(rowLabel)
                .seatNumber(seatNumber)
                .build());
    }

    private void updateSeatStatus(Long seatId, String status) {
        jdbcTemplate.update("UPDATE seats SET status = ? WHERE id = ?", status, seatId);
    }

    private long insertReservation(long memberId, long scheduleId, String status) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Timestamp nowTs = Timestamp.from(now);
        Timestamp expiresAtTs = Timestamp.from(now.plusSeconds(600));
        Timestamp confirmedAtTs = "CONFIRMED".equals(status) ? nowTs : null;
        Timestamp expiredAtTs = "EXPIRED".equals(status) ? nowTs : null;
        Timestamp canceledAtTs = "CANCELED".equals(status) ? nowTs : null;

        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO reservations (
                    member_id, schedule_id, status, total_amount, expires_at,
                    confirmed_at, expired_at, canceled_at, version, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
                RETURNING id
                """,
                Long.class,
                memberId,
                scheduleId,
                status,
                SEAT_PRICE,
                expiresAtTs,
                confirmedAtTs,
                expiredAtTs,
                canceledAtTs,
                nowTs,
                nowTs);
        return id == null ? -1L : id;
    }

    private void insertReservationSeat(long reservationId, Seat seat) {
        insertReservationSeat(reservationId, seat.getId(), seat.getSection(), seat.getRowLabel(), seat.getSeatNumber());
    }

    private void insertReservationSeat(
            long reservationId, long seatId, String section, String rowLabel, String seatNumber) {
        Timestamp nowTs = Timestamp.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));
        jdbcTemplate.update(
                """
                INSERT INTO reservation_seats (
                    reservation_id, seat_id, section, row_label, seat_number,
                    seat_grade_name, price, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                reservationId,
                seatId,
                section,
                rowLabel,
                seatNumber,
                seatGrade.getName(),
                SEAT_PRICE,
                nowTs,
                nowTs);
    }
}
