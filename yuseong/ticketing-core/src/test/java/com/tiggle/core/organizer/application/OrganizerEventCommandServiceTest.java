package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class OrganizerEventCommandServiceTest {

    private static final Long ORGANIZER_ID = 10L;
    private static final Long OTHER_ORGANIZER_ID = 20L;
    private static final Long EVENT_ID = 100L;
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T00:00:00Z");

    @Mock
    private EventRepository eventRepository;

    @Mock
    private EventScheduleRepository eventScheduleRepository;

    private OrganizerEventCommandService organizerEventCommandService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        organizerEventCommandService =
                new OrganizerEventCommandService(eventRepository, eventScheduleRepository, fixedClock);
    }

    @Test
    @DisplayName("유효한 입력으로 행사를 등록하면 저장된 행사를 반환한다")
    void createsEventSuccessfully() {
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            ReflectionTestUtils.setField(event, "id", EVENT_ID);
            return event;
        });

        EventResult created = organizerEventCommandService.createEvent(CreateEventCommand.builder()
                .organizerId(ORGANIZER_ID)
                .title("티글 콘서트")
                .description("연말 단독 콘서트입니다.")
                .venue("올림픽홀")
                .category(EventCategory.CONCERT)
                .build());

        assertThat(created.id()).isEqualTo(EVENT_ID);
        assertThat(created.organizerId()).isEqualTo(ORGANIZER_ID);
        assertThat(created.title()).isEqualTo("티글 콘서트");
        assertThat(created.description()).isEqualTo("연말 단독 콘서트입니다.");
        assertThat(created.venue()).isEqualTo("올림픽홀");
        assertThat(created.category()).isEqualTo(EventCategory.CONCERT);
        verify(eventRepository).save(any(Event.class));
    }

    @Test
    @DisplayName("수정할 필드가 모두 null이면 저장소를 조회하지 않고 INVALID_EVENT_INPUT 예외를 던진다")
    void rejectsEmptyUpdateWithoutRepositoryLookup() {
        UpdateEventCommand emptyCommand = UpdateEventCommand.builder()
                .organizerId(ORGANIZER_ID)
                .eventId(EVENT_ID)
                .build();

        assertThatThrownBy(() -> organizerEventCommandService.updateEvent(emptyCommand))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_EVENT_INPUT);

        verifyNoInteractions(eventRepository, eventScheduleRepository);
    }

    @Test
    @DisplayName("존재하지 않는 행사 수정 요청 시 EVENT_NOT_FOUND 예외를 던진다")
    void rejectsUpdateWhenEventDoesNotExist() {
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.empty());
        UpdateEventCommand command = UpdateEventCommand.builder()
                .organizerId(ORGANIZER_ID)
                .eventId(EVENT_ID)
                .title("수정 제목")
                .build();

        assertThatThrownBy(() -> organizerEventCommandService.updateEvent(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_NOT_FOUND);

        verifyNoInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("다른 주최자가 행사 수정을 시도하면 회차 조회 없이 EVENT_FORBIDDEN 예외를 던진다")
    void rejectsUpdateByOtherOrganizerWithoutScheduleLookup() {
        Event event = createPersistedEvent();
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));
        UpdateEventCommand command = UpdateEventCommand.builder()
                .organizerId(OTHER_ORGANIZER_ID)
                .eventId(EVENT_ID)
                .title("수정 제목")
                .build();

        assertThatThrownBy(() -> organizerEventCommandService.updateEvent(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_FORBIDDEN);

        verifyNoInteractions(eventScheduleRepository);
    }

    @Test
    @DisplayName("OPEN 또는 CLOSED이거나 오픈 시각이 도래한 회차가 하나라도 존재하면 소유 주최자라도 EVENT_NOT_MODIFIABLE 예외로 수정을 차단한다")
    void rejectsUpdateWhenNonModifiableScheduleExists() {
        Event event = createPersistedEvent();
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));
        given(eventScheduleRepository.existsNonModifiableSchedule(
                        EVENT_ID, List.of(ScheduleStatus.OPEN, ScheduleStatus.CLOSED), FIXED_NOW))
                .willReturn(true);
        UpdateEventCommand command = UpdateEventCommand.builder()
                .organizerId(ORGANIZER_ID)
                .eventId(EVENT_ID)
                .title("수정 제목")
                .build();

        assertThatThrownBy(() -> organizerEventCommandService.updateEvent(command))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_NOT_MODIFIABLE);

        assertThat(event.getTitle()).isEqualTo("원래 제목");
    }

    @Test
    @DisplayName("수정 불가 회차가 없으면 전달된 필드만 갱신하고 null 필드는 기존 값을 유지한다")
    void updatesOnlyProvidedFieldsWhenModifiable() {
        Event event = createPersistedEvent();
        given(eventRepository.findByIdWithOptimisticForceIncrement(EVENT_ID)).willReturn(Optional.of(event));
        given(eventScheduleRepository.existsNonModifiableSchedule(
                        EVENT_ID, List.of(ScheduleStatus.OPEN, ScheduleStatus.CLOSED), FIXED_NOW))
                .willReturn(false);

        EventResult updated = organizerEventCommandService.updateEvent(UpdateEventCommand.builder()
                .organizerId(ORGANIZER_ID)
                .eventId(EVENT_ID)
                .title("변경된 제목")
                .venue("변경된 장소")
                .build());

        assertThat(updated.title()).isEqualTo("변경된 제목");
        assertThat(updated.description()).isEqualTo("원래 설명");
        assertThat(updated.venue()).isEqualTo("변경된 장소");
        assertThat(updated.category()).isEqualTo(EventCategory.CONCERT);
    }

    private Event createPersistedEvent() {
        Event event = Event.builder()
                .organizerId(ORGANIZER_ID)
                .title("원래 제목")
                .description("원래 설명")
                .venue("원래 장소")
                .category(EventCategory.CONCERT)
                .build();
        ReflectionTestUtils.setField(event, "id", EVENT_ID);
        return event;
    }
}
