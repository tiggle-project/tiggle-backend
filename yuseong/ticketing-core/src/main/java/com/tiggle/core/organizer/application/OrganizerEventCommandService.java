package com.tiggle.core.organizer.application;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventRepository;
import com.tiggle.core.organizer.domain.EventScheduleRepository;
import com.tiggle.core.organizer.domain.EventUpdateSpec;
import com.tiggle.core.organizer.domain.OrganizerErrorCode;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 주최자의 행사 등록과 수정 명령을 처리하는 애플리케이션 서비스입니다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrganizerEventCommandService {

    private static final List<ScheduleStatus> NON_MODIFIABLE_STATUSES =
            List.of(ScheduleStatus.OPEN, ScheduleStatus.CLOSED);

    private final EventRepository eventRepository;
    private final EventScheduleRepository eventScheduleRepository;
    private final Clock clock;

    @Transactional
    public EventResult createEvent(CreateEventCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Long organizerId = Objects.requireNonNull(command.organizerId(), "organizerId must not be null");

        Event event = Event.builder()
                .organizerId(organizerId)
                .title(command.title())
                .description(command.description())
                .venue(command.venue())
                .category(command.category())
                .build();
        Event saved = eventRepository.save(event);

        log.info(
                "행사를 등록했습니다. eventId={}, organizerId={}, category={}",
                saved.getId(),
                saved.getOrganizerId(),
                saved.getCategory());
        return EventResult.from(saved);
    }

    @Transactional
    public EventResult updateEvent(UpdateEventCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Long organizerId = Objects.requireNonNull(command.organizerId(), "organizerId must not be null");
        Long eventId = Objects.requireNonNull(command.eventId(), "eventId must not be null");

        if (!command.hasAnyField()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_EVENT_INPUT, "수정할 항목을 하나 이상 입력해야 합니다.");
        }

        // 스케줄러가 예매를 오픈하는 작업과의 TOCTOU 경합을 차단하기 위해 Event의 @Version을 강제 증가시키며 조회합니다.
        Event event = eventRepository
                .findByIdWithOptimisticForceIncrement(eventId)
                .orElseThrow(() -> new BusinessException(OrganizerErrorCode.EVENT_NOT_FOUND));
        event.validateOwner(organizerId);

        boolean hasNonModifiableSchedule =
                eventScheduleRepository.existsNonModifiableSchedule(eventId, NON_MODIFIABLE_STATUSES, clock.instant());
        EventUpdateSpec updateSpec = EventUpdateSpec.builder()
                .title(command.title() != null ? command.title() : event.getTitle())
                .description(command.description() != null ? command.description() : event.getDescription())
                .venue(command.venue() != null ? command.venue() : event.getVenue())
                .category(command.category() != null ? command.category() : event.getCategory())
                .build();
        event.update(organizerId, updateSpec, hasNonModifiableSchedule);

        log.info("행사를 수정했습니다. eventId={}, organizerId={}", event.getId(), organizerId);
        return EventResult.from(event);
    }
}
