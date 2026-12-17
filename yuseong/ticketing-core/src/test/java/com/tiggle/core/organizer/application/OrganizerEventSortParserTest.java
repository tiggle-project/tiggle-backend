package com.tiggle.core.organizer.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Sort;

class OrganizerEventSortParserTest {

    @Test
    @DisplayName("정렬 파라미터가 null이거나 비어 있으면 기본 정렬 createdAt DESC, id DESC를 반환한다")
    void returnsDefaultSortWhenNullOrBlank() {
        Sort expected = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

        assertThat(OrganizerEventSortParser.parse(null)).isEqualTo(expected);
        assertThat(OrganizerEventSortParser.parse("   ")).isEqualTo(expected);
    }

    @Test
    @DisplayName("허용된 필드와 방향을 파싱하고 id 외 필드에는 보조 정렬 id DESC를 덧붙인다")
    void parsesAllowedFieldAndDirectionWithDeterministicTieBreaker() {
        assertThat(OrganizerEventSortParser.parse("createdAt,asc"))
                .isEqualTo(Sort.by(Sort.Order.asc("createdAt"), Sort.Order.desc("id")));
        assertThat(OrganizerEventSortParser.parse("title,DESC"))
                .isEqualTo(Sort.by(Sort.Order.desc("title"), Sort.Order.desc("id")));
        assertThat(OrganizerEventSortParser.parse("title"))
                .isEqualTo(Sort.by(Sort.Order.asc("title"), Sort.Order.desc("id")));
    }

    @Test
    @DisplayName("정렬 필드가 id이면 중복 보조 정렬 없이 단일 id 정렬만 반환한다")
    void doesNotDuplicateIdOrderWhenPrimaryFieldIsId() {
        assertThat(OrganizerEventSortParser.parse("id,asc")).isEqualTo(Sort.by(Sort.Order.asc("id")));
        assertThat(OrganizerEventSortParser.parse("id,desc")).isEqualTo(Sort.by(Sort.Order.desc("id")));
        assertThat(OrganizerEventSortParser.parse("id")).isEqualTo(Sort.by(Sort.Order.asc("id")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"venue,asc", "organizerId,desc", "createdAt,up", "createdAt,", ",asc", "title,asc,id"})
    @DisplayName("미허용 필드나 잘못된 정렬 방향과 형식은 INVALID_INPUT 예외를 던진다")
    void rejectsInvalidSortParameter(String invalidSort) {
        assertThatThrownBy(() -> OrganizerEventSortParser.parse(invalidSort))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.INVALID_INPUT);
    }
}
