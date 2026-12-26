package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class EventScheduleTest {

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

    @Test
    void 시각_순서_제약을_만족하면_SCHEDULED_상태의_회차가_생성된다() {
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
    void 예매_마감_시각과_공연_일시가_같은_경계값도_허용된다() {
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
    void 예매_오픈_시각이_현재_시각_이하이면_예외가_발생한다() {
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
    void 예매_마감_시각이_오픈_시각_이하이거나_공연_일시_이후이면_예외가_발생한다() {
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
    void 기준_시각_now가_누락되면_시각_예외가_발생한다() {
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
    void SCHEDULED에서_OPEN과_CLOSED로_순차_전이할_수_있다() {
        EventSchedule schedule = createValidSchedule();

        schedule.open();
        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.OPEN);

        schedule.close();
        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    void SCHEDULED에서_곧바로_CLOSED로_전이할_수_있다() {
        EventSchedule schedule = createValidSchedule();

        schedule.close();

        assertThat(schedule.getStatus()).isEqualTo(ScheduleStatus.CLOSED);
    }

    @Test
    void 이미_OPEN이거나_CLOSED인_회차의_잘못된_상태_전이는_거절된다() {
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
    void 좌석_배치_변경은_SCHEDULED_상태이고_오픈_시각_이전일_때만_허용된다() {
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
    void effectiveStatus는_서버_시각과_경계값에_따라_유효_상태를_계산하고_CLOSED는_항상_유지한다() {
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
    void isBookableAt은_CLOSED가_아니고_오픈_이상_마감_미만일_때만_true를_반환한다() {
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
