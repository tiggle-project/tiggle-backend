package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EventTest {

    @Test
    @DisplayName("유효한 정보로 행사를 생성하면 앞뒤 공백이 정리되어 저장된다")
    void trimsFieldsWhenCreatingValidEvent() {
        Event event = Event.builder()
                .organizerId(10L)
                .title("  티글 콘서트  ")
                .description("  공연 소개입니다.  ")
                .venue("  올림픽홀  ")
                .category(EventCategory.CONCERT)
                .build();

        assertThat(event.getOrganizerId()).isEqualTo(10L);
        assertThat(event.getTitle()).isEqualTo("티글 콘서트");
        assertThat(event.getDescription()).isEqualTo("공연 소개입니다.");
        assertThat(event.getVenue()).isEqualTo("올림픽홀");
        assertThat(event.getCategory()).isEqualTo(EventCategory.CONCERT);
    }

    @Test
    @DisplayName("제목이나 설명이나 장소가 공백이면 도메인 예외가 발생한다")
    void rejectsBlankTitleDescriptionOrVenue() {
        assertThatThrownBy(() -> Event.builder()
                        .organizerId(10L)
                        .title("   ")
                        .description("설명")
                        .venue("장소")
                        .category(EventCategory.CONCERT)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_EVENT_INPUT);

        assertThatThrownBy(() -> Event.builder()
                        .organizerId(10L)
                        .title("제목")
                        .description("")
                        .venue("장소")
                        .category(EventCategory.CONCERT)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_EVENT_INPUT);

        assertThatThrownBy(() -> Event.builder()
                        .organizerId(10L)
                        .title("제목")
                        .description("설명")
                        .venue(null)
                        .category(EventCategory.CONCERT)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_EVENT_INPUT);
    }

    @Test
    @DisplayName("카테고리가 없으면 도메인 예외가 발생한다")
    void rejectsNullCategory() {
        assertThatThrownBy(() -> Event.builder()
                        .organizerId(10L)
                        .title("제목")
                        .description("설명")
                        .venue("장소")
                        .category(null)
                        .build())
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.INVALID_EVENT_INPUT);
    }

    @Test
    @DisplayName("소유 주최자가 아니면 권한 예외가 발생한다")
    void rejectsNonOwnerOrganizer() {
        Event event = Event.builder()
                .organizerId(10L)
                .title("제목")
                .description("설명")
                .venue("장소")
                .category(EventCategory.MUSICAL)
                .build();

        assertThatThrownBy(() -> event.validateOwner(99L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_FORBIDDEN);

        assertThatThrownBy(() -> event.validateOwner(null))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_FORBIDDEN);
    }

    @Test
    @DisplayName("오픈되거나 마감된 회차가 없으면 소유 주최자가 행사 정보를 수정할 수 있다")
    void updatesEventWhenNoOpenedOrClosedScheduleExists() {
        Event event = Event.builder()
                .organizerId(10L)
                .title("기존 제목")
                .description("기존 설명")
                .venue("기존 장소")
                .category(EventCategory.CONCERT)
                .build();

        event.update(
                10L,
                EventUpdateSpec.builder()
                        .title("수정 제목")
                        .description("수정 설명")
                        .venue("수정 장소")
                        .category(EventCategory.FESTIVAL)
                        .build(),
                false);

        assertThat(event.getTitle()).isEqualTo("수정 제목");
        assertThat(event.getDescription()).isEqualTo("수정 설명");
        assertThat(event.getVenue()).isEqualTo("수정 장소");
        assertThat(event.getCategory()).isEqualTo(EventCategory.FESTIVAL);
    }

    @Test
    @DisplayName("오픈되거나 마감된 회차가 있으면 소유 주최자라도 행사 수정 시 충돌 예외가 발생한다")
    void rejectsUpdateWhenOpenedOrClosedScheduleExists() {
        Event event = Event.builder()
                .organizerId(10L)
                .title("기존 제목")
                .description("기존 설명")
                .venue("기존 장소")
                .category(EventCategory.CONCERT)
                .build();

        EventUpdateSpec updateSpec = EventUpdateSpec.builder()
                .title("수정 제목")
                .description("수정 설명")
                .venue("수정 장소")
                .category(EventCategory.FESTIVAL)
                .build();

        assertThatThrownBy(() -> event.update(10L, updateSpec, true))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_NOT_MODIFIABLE);
    }

    @Test
    @DisplayName("다른 주최자가 행사를 수정하려 하면 회차 상태와 무관하게 권한 예외가 발생한다")
    void rejectsUpdateByOtherOrganizerRegardlessOfScheduleStatus() {
        Event event = Event.builder()
                .organizerId(10L)
                .title("기존 제목")
                .description("기존 설명")
                .venue("기존 장소")
                .category(EventCategory.CONCERT)
                .build();

        EventUpdateSpec updateSpec = EventUpdateSpec.builder()
                .title("수정 제목")
                .description("수정 설명")
                .venue("수정 장소")
                .category(EventCategory.FESTIVAL)
                .build();

        assertThatThrownBy(() -> event.update(99L, updateSpec, true))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(OrganizerErrorCode.EVENT_FORBIDDEN);
    }
}
