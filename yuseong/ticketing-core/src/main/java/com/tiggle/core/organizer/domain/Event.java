package com.tiggle.core.organizer.domain;

import com.tiggle.core.common.entity.BaseTimeEntity;
import com.tiggle.core.common.error.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Event extends BaseTimeEntity {

    private static final int MAX_TITLE_LENGTH = 200;
    private static final int MAX_VENUE_LENGTH = 200;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // auth 도메인과의 결합을 피하기 위해 Member 직접 연관 대신 식별자만 간접 참조합니다.
    @Column(name = "organizer_id", nullable = false)
    private Long organizerId;

    @Column(name = "title", nullable = false, length = MAX_TITLE_LENGTH)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "venue", nullable = false, length = MAX_VENUE_LENGTH)
    private String venue;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 30)
    private EventCategory category;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Builder
    private Event(Long organizerId, String title, String description, String venue, EventCategory category) {
        this.organizerId = Objects.requireNonNull(organizerId, "organizerId must not be null");
        this.title = validateText(title, MAX_TITLE_LENGTH, "행사 제목");
        this.description = validateDescription(description);
        this.venue = validateText(venue, MAX_VENUE_LENGTH, "행사 장소");
        this.category = validateCategory(category);
    }

    public void validateOwner(Long requesterId) {
        if (requesterId == null || !this.organizerId.equals(requesterId)) {
            throw new BusinessException(OrganizerErrorCode.EVENT_FORBIDDEN);
        }
    }

    public void update(
            Long requesterId,
            String title,
            String description,
            String venue,
            EventCategory category,
            boolean hasOpenedOrClosedSchedule) {
        validateOwner(requesterId);
        if (hasOpenedOrClosedSchedule) {
            throw new BusinessException(OrganizerErrorCode.EVENT_NOT_MODIFIABLE);
        }
        this.title = validateText(title, MAX_TITLE_LENGTH, "행사 제목");
        this.description = validateDescription(description);
        this.venue = validateText(venue, MAX_VENUE_LENGTH, "행사 장소");
        this.category = validateCategory(category);
    }

    private String validateText(String value, int maxLength, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_EVENT_INPUT, fieldName + "은(는) 비어 있을 수 없습니다.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(
                    OrganizerErrorCode.INVALID_EVENT_INPUT, fieldName + "은(는) " + maxLength + "자를 초과할 수 없습니다.");
        }
        return trimmed;
    }

    private String validateDescription(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(OrganizerErrorCode.INVALID_EVENT_INPUT, "행사 설명은 비어 있을 수 없습니다.");
        }
        return value.trim();
    }

    private EventCategory validateCategory(EventCategory value) {
        if (value == null) {
            throw new BusinessException(OrganizerErrorCode.INVALID_EVENT_INPUT, "행사 카테고리는 필수입니다.");
        }
        return value;
    }
}
