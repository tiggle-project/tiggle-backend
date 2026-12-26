package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import org.junit.jupiter.api.Test;

class EventTest {

    @Test
    void 유효한_정보로_행사를_생성하면_앞뒤_공백이_정리되어_저장된다() {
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
    void 제목이나_설명이나_장소가_공백이면_도메인_예외가_발생한다() {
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
    void 카테고리가_없으면_도메인_예외가_발생한다() {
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
    void 소유_주최자가_아니면_권한_예외가_발생한다() {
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
    void 오픈되거나_마감된_회차가_없으면_소유_주최자가_행사_정보를_수정할_수_있다() {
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
    void 오픈되거나_마감된_회차가_있으면_소유_주최자라도_행사_수정시_충돌_예외가_발생한다() {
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
    void 타_주최자가_행사를_수정하려_하면_회차_상태와_무관하게_권한_예외가_발생한다() {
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
