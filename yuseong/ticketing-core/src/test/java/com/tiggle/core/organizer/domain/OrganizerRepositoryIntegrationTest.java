package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.TestcontainersConfiguration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class OrganizerRepositoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private EventScheduleRepository eventScheduleRepository;

    @Autowired
    private SeatGradeRepository seatGradeRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private EventImageRepository eventImageRepository;

    @AfterEach
    void tearDown() {
        seatRepository.deleteAllInBatch();
        seatGradeRepository.deleteAllInBatch();
        eventImageRepository.deleteAllInBatch();
        eventScheduleRepository.deleteAllInBatch();
        eventRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("Flyway V4 테이블에 행사, 회차, 등급, 좌석, 이미지를 저장하고 조회할 수 있다")
    void savesAndQueriesOrganizerEntitiesInV4Tables() {
        Event event = eventRepository.saveAndFlush(Event.builder()
                .organizerId(100L)
                .title("티글 락 페스티벌")
                .description("여름 페스티벌입니다.")
                .venue("잠실 주경기장")
                .category(EventCategory.FESTIVAL)
                .build());

        EventSchedule schedule = eventScheduleRepository.saveAndFlush(EventSchedule.builder()
                .eventId(event.getId())
                .performanceAt(NOW.plusSeconds(10800))
                .salesOpenAt(NOW.plusSeconds(3600))
                .salesCloseAt(NOW.plusSeconds(7200))
                .now(NOW)
                .build());

        SeatGrade grade = seatGradeRepository.saveAndFlush(SeatGrade.builder()
                .scheduleId(schedule.getId())
                .name("VIP")
                .price(150000)
                .build());

        Seat seat = seatRepository.saveAndFlush(Seat.builder()
                .scheduleId(schedule.getId())
                .seatGradeId(grade.getId())
                .section("A")
                .rowLabel("1")
                .seatNumber("1")
                .build());

        EventImage image = eventImageRepository.saveAndFlush(EventImage.builder()
                .eventId(event.getId())
                .objectKey(EventImage.generateObjectKey(event.getId(), "image/webp"))
                .contentType("image/webp")
                .fileSize(204800L)
                .currentImageCount(0L)
                .build());

        assertThat(event.getId()).isNotNull();
        assertThat(event.getVersion()).isEqualTo(0L);
        assertThat(event.getCreatedAt()).isNotNull();
        assertThat(event.getUpdatedAt()).isNotNull();

        assertThat(schedule.getId()).isNotNull();
        assertThat(schedule.getVersion()).isEqualTo(0L);
        assertThat(eventScheduleRepository.findByEventIdOrderByPerformanceAtAsc(event.getId()))
                .hasSize(1);
        assertThat(eventScheduleRepository.existsByEventIdAndStatusIn(
                        event.getId(), List.of(ScheduleStatus.OPEN, ScheduleStatus.CLOSED)))
                .isFalse();

        assertThat(seatGradeRepository.findByScheduleIdOrderByIdAsc(schedule.getId()))
                .extracting(SeatGrade::getName)
                .containsExactly("VIP");

        assertThat(seatRepository.findByScheduleIdOrderByIdAsc(schedule.getId()))
                .extracting(Seat::getId)
                .containsExactly(seat.getId());

        assertThat(eventImageRepository.countByEventId(event.getId())).isEqualTo(1L);
        assertThat(eventImageRepository.findByEventIdOrderByIdAsc(event.getId()))
                .extracting(EventImage::getObjectKey)
                .containsExactly(image.getObjectKey());
    }

    @Test
    @DisplayName("동일 회차에 중복 등급명을 저장하면 DB 유니크 제약으로 실패한다")
    void rejectsDuplicateGradeNameInSameSchedule() {
        Event event = saveEvent("콘서트", "공연장", EventCategory.CONCERT);
        EventSchedule schedule = saveSchedule(event.getId(), 10800);

        seatGradeRepository.saveAndFlush(SeatGrade.builder()
                .scheduleId(schedule.getId())
                .name("VIP")
                .price(150000)
                .build());

        assertThatThrownBy(() -> seatGradeRepository.saveAndFlush(SeatGrade.builder()
                        .scheduleId(schedule.getId())
                        .name("VIP")
                        .price(120000)
                        .build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("동일 회차에 중복 좌석 좌표를 저장하면 DB 유니크 제약으로 실패한다")
    void rejectsDuplicateSeatCoordinateInSameSchedule() {
        Event event = saveEvent("콘서트", "공연장", EventCategory.CONCERT);
        EventSchedule schedule = saveSchedule(event.getId(), 10800);
        SeatGrade grade = seatGradeRepository.saveAndFlush(SeatGrade.builder()
                .scheduleId(schedule.getId())
                .name("R")
                .price(100000)
                .build());

        seatRepository.saveAndFlush(Seat.builder()
                .scheduleId(schedule.getId())
                .seatGradeId(grade.getId())
                .section("A")
                .rowLabel("1")
                .seatNumber("10")
                .build());

        assertThatThrownBy(() -> seatRepository.saveAndFlush(Seat.builder()
                        .scheduleId(schedule.getId())
                        .seatGradeId(grade.getId())
                        .section("A")
                        .rowLabel("1")
                        .seatNumber("10")
                        .build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("중복 object_key를 저장하면 DB 유니크 제약으로 실패한다")
    void rejectsDuplicateObjectKey() {
        Event event = saveEvent("전시회", "미술관", EventCategory.EXHIBITION);
        String duplicateKey = EventImage.generateObjectKey(event.getId(), "image/png");

        eventImageRepository.saveAndFlush(EventImage.builder()
                .eventId(event.getId())
                .objectKey(duplicateKey)
                .contentType("image/png")
                .fileSize(1024L)
                .currentImageCount(0L)
                .build());

        assertThatThrownBy(() -> eventImageRepository.saveAndFlush(EventImage.builder()
                        .eventId(event.getId())
                        .objectKey(duplicateKey)
                        .contentType("image/png")
                        .fileSize(2048L)
                        .currentImageCount(1L)
                        .build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("서로 다른 회차에는 같은 등급명과 좌석 좌표를 저장할 수 있다")
    void allowsSameGradeNameAndSeatCoordinateAcrossDifferentSchedules() {
        Event event = saveEvent("뮤지컬", "대극장", EventCategory.MUSICAL);
        EventSchedule firstSchedule = saveSchedule(event.getId(), 10800);
        EventSchedule secondSchedule = saveSchedule(event.getId(), 21600);

        SeatGrade firstGrade = seatGradeRepository.saveAndFlush(SeatGrade.builder()
                .scheduleId(firstSchedule.getId())
                .name("VIP")
                .price(150000)
                .build());
        SeatGrade secondGrade = seatGradeRepository.saveAndFlush(SeatGrade.builder()
                .scheduleId(secondSchedule.getId())
                .name("VIP")
                .price(150000)
                .build());

        Seat firstSeat = seatRepository.saveAndFlush(Seat.builder()
                .scheduleId(firstSchedule.getId())
                .seatGradeId(firstGrade.getId())
                .section("A")
                .rowLabel("1")
                .seatNumber("1")
                .build());
        Seat secondSeat = seatRepository.saveAndFlush(Seat.builder()
                .scheduleId(secondSchedule.getId())
                .seatGradeId(secondGrade.getId())
                .section("A")
                .rowLabel("1")
                .seatNumber("1")
                .build());

        assertThat(firstSeat.getId()).isNotEqualTo(secondSeat.getId());
    }

    private Event saveEvent(String title, String venue, EventCategory category) {
        return eventRepository.saveAndFlush(Event.builder()
                .organizerId(100L)
                .title(title)
                .description("설명")
                .venue(venue)
                .category(category)
                .build());
    }

    private EventSchedule saveSchedule(Long eventId, long performanceOffsetSeconds) {
        return eventScheduleRepository.saveAndFlush(EventSchedule.builder()
                .eventId(eventId)
                .performanceAt(NOW.plusSeconds(performanceOffsetSeconds))
                .salesOpenAt(NOW.plusSeconds(3600))
                .salesCloseAt(NOW.plusSeconds(7200))
                .now(NOW)
                .build());
    }
}
