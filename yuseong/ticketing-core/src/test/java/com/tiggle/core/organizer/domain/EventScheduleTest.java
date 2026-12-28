package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EventScheduleTest {

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

    @Test
    @DisplayName("시각 순서 제약을 만족하면 SCHEDULED 상태의 회차가 생성된다")
    void createsScheduledEventScheduleWhenTimeOrderIsValid() {
        Instant salesOpenAt = NOW.plusSeconds(3600);
        Instant salesCloseAt = NOW.plusSeconds(7200);
        Instant performanceAt = NOW.plusSeconds(10800);

        EventSchedule schedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(performanceAt)
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .now(NOW)
                .build();

        assertThat(schedule.getEventId()).isEqualTo(1L);
        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(schedule.getSalesOpenAt()).isEqualTo(salesOpenAt);
        assertThat(schedule.getSalesCloseAt()).isEqualTo(salesCloseAt);
        assertThat(schedule.getPerformanceAt()).isEqualTo(performanceAt);
    }

    @Test
    @DisplayName("예매 마감 시각과 공연 일시가 같은 경계값도 허용된다")
    void allowsSalesCloseAtEqualToPerformanceAt() {
        Instant salesOpenAt = NOW.plusSeconds(3600);
        Instant salesCloseAt = NOW.plusSeconds(7200);

        EventSchedule schedule = EventSchedule.builder()
                .eventId(1L)
                .performanceAt(salesCloseAt)
                .salesOpenAt(salesOpenAt)
                .salesCloseAt(salesCloseAt)
                .now(NOW)
                .build();

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(schedule.getSalesCloseAt()).isEqualTo(schedule.getPerformanceAt());
    }

    @Test
    @DisplayName("예매 오픈 시각이 현재 시각 이하이면 예외가 발생한다")
    void rejectsSalesOpenAtNotAfterNow() {
        Instant salesCloseAt = NOW.plusSeconds(7200);
        Instant performanceAt = NOW.plusSeconds(10800);

        assertThatThrownBy(() -> EventSchedule.builder()
                        .eventId(1L)
                        .performanceAt(performanceAt)
                        .salesOpenAt(NOW)
                        .salesCloseAt(salesCloseAt)
                        .now(NOW)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);

        assertThatThrownBy(() -> EventSchedule.builder()
                        .eventId(1L)
                        .performanceAt(performanceAt)
                        .salesOpenAt(NOW.minusSeconds(1))
                        .salesCloseAt(salesCloseAt)
                        .now(NOW)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);
    }

    @Test
    @DisplayName("예매 마감 시각이 오픈 시각 이하이거나 공연 일시 이후이면 예외가 발생한다")
    void rejectsInvalidSalesCloseAtBoundary() {
        Instant salesOpenAt = NOW.plusSeconds(3600);
        Instant performanceAt = NOW.plusSeconds(10800);

        assertThatThrownBy(() -> EventSchedule.builder()
                        .eventId(1L)
                        .performanceAt(performanceAt)
                        .salesOpenAt(salesOpenAt)
                        .salesCloseAt(salesOpenAt)
                        .now(NOW)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);

        assertThatThrownBy(() -> EventSchedule.builder()
                        .eventId(1L)
                        .performanceAt(performanceAt)
                        .salesOpenAt(salesOpenAt)
                        .salesCloseAt(performanceAt.plusSeconds(1))
                        .now(NOW)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);
    }

    @Test
    @DisplayName("기준 시각 now가 누락되면 시각 예외가 발생한다")
    void rejectsNullReferenceNow() {
        Instant salesOpenAt = NOW.plusSeconds(3600);
        Instant salesCloseAt = NOW.plusSeconds(7200);
        Instant performanceAt = NOW.plusSeconds(10800);

        assertThatThrownBy(() -> EventSchedule.builder()
                        .eventId(1L)
                        .performanceAt(performanceAt)
                        .salesOpenAt(salesOpenAt)
                        .salesCloseAt(salesCloseAt)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_TIME);
    }

    @Test
    @DisplayName("SCHEDULED에서 OPEN과 CLOSED로 순차 전이할 수 있다")
    void transitionsFromScheduledToOpenThenClosed() {
        EventSchedule schedule = createValidSchedule();

        schedule.open();
        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);

        schedule.close();
        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    @DisplayName("SCHEDULED에서 곧바로 CLOSED로 전이할 수 있다")
    void transitionsDirectlyFromScheduledToClosed() {
        EventSchedule schedule = createValidSchedule();

        schedule.close();

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    @DisplayName("이미 OPEN이거나 CLOSED인 회차의 잘못된 상태 전이는 거절된다")
    void rejectsInvalidTransitionsFromOpenOrClosed() {
        EventSchedule opened = createValidSchedule();
        opened.open();

        assertThatThrownBy(opened::open)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_STATUS_TRANSITION);

        opened.close();
        assertThatThrownBy(opened::open)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_STATUS_TRANSITION);
        assertThatThrownBy(opened::close)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_SCHEDULE_STATUS_TRANSITION);
    }

    @Test
    @DisplayName("좌석 배치 변경은 SCHEDULED 상태이고 오픈 시각 이전일 때만 허용된다")
    void allowsSeatLayoutModificationOnlyWhenScheduledAndBeforeSalesOpen() {
        EventSchedule schedule = createValidSchedule();
        Instant salesOpenAt = schedule.getSalesOpenAt();

        schedule.validateSeatLayoutModifiable(salesOpenAt.minusSeconds(1));

        assertThatThrownBy(() -> schedule.validateSeatLayoutModifiable(salesOpenAt))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);

        assertThatThrownBy(() -> schedule.validateSeatLayoutModifiable(salesOpenAt.plusSeconds(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);

        schedule.open();
        assertThatThrownBy(() -> schedule.validateSeatLayoutModifiable(NOW))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);

        schedule.close();
        assertThatThrownBy(() -> schedule.validateSeatLayoutModifiable(NOW))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.SEAT_LAYOUT_NOT_MODIFIABLE);
    }

    @Test
    @DisplayName("effectiveStatus는 서버 시각과 경계값에 따라 유효 상태를 계산하고 CLOSED는 항상 유지한다")
    void calculatesEffectiveStatusByTimeAndKeepsClosed() {
        EventSchedule schedule = createValidSchedule();
        Instant salesOpenAt = schedule.getSalesOpenAt();
        Instant salesCloseAt = schedule.getSalesCloseAt();

        assertThat(schedule.effectiveStatus(salesOpenAt.minusSeconds(1))).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(schedule.effectiveStatus(salesOpenAt)).isEqualTo(ScheduleStatus.OPEN);
        assertThat(schedule.effectiveStatus(salesCloseAt.minusSeconds(1))).isEqualTo(ScheduleStatus.OPEN);
        assertThat(schedule.effectiveStatus(salesCloseAt)).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(schedule.effectiveStatus(salesCloseAt.plusSeconds(1))).isEqualTo(ScheduleStatus.CLOSED);

        schedule.open();
        assertThat(schedule.effectiveStatus(salesOpenAt.minusSeconds(1))).isEqualTo(ScheduleStatus.SCHEDULED);
        assertThat(schedule.effectiveStatus(salesOpenAt)).isEqualTo(ScheduleStatus.OPEN);
        assertThat(schedule.effectiveStatus(salesCloseAt)).isEqualTo(ScheduleStatus.CLOSED);

        schedule.close();
        assertThat(schedule.effectiveStatus(NOW)).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(schedule.effectiveStatus(salesOpenAt)).isEqualTo(ScheduleStatus.CLOSED);
        assertThat(schedule.effectiveStatus(salesCloseAt)).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    @DisplayName("isBookableAt은 CLOSED가 아니고 오픈 이상 마감 미만일 때만 true를 반환한다")
    void returnsTrueFromIsBookableAtOnlyDuringOpenWindow() {
        EventSchedule schedule = createValidSchedule();
        Instant salesOpenAt = schedule.getSalesOpenAt();
        Instant salesCloseAt = schedule.getSalesCloseAt();

        assertThat(schedule.isBookableAt(salesOpenAt.minusSeconds(1))).isFalse();
        assertThat(schedule.isBookableAt(salesOpenAt)).isTrue();
        assertThat(schedule.isBookableAt(salesCloseAt.minusSeconds(1))).isTrue();
        assertThat(schedule.isBookableAt(salesCloseAt)).isFalse();

        schedule.close();
        assertThat(schedule.isBookableAt(salesOpenAt)).isFalse();
    }

    private EventSchedule createValidSchedule() {
        return EventSchedule.builder()
                .eventId(1L)
                .performanceAt(NOW.plusSeconds(10800))
                .salesOpenAt(NOW.plusSeconds(3600))
                .salesCloseAt(NOW.plusSeconds(7200))
                .now(NOW)
                .build();
    }
}
