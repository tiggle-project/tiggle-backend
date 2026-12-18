package com.tiggle.core.organizer.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EventSearchConditionTest {

    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-12-31T23:59:59Z");

    @Test
    @DisplayName("from이 to보다 늦으면 INVALID_INPUT 예외를 던진다")
    void throwsInvalidInputWhenFromIsAfterTo() {
        assertThatThrownBy(() -> new EventSearchCondition(EventCategory.CONCERT, END, START, ScheduleStatus.OPEN))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("from과 to가 같거나 한쪽만 주어져도 유효한 검색 조건으로 생성된다")
    void allowsEqualBoundsAndHalfOpenRanges() {
        EventSearchCondition exactPoint = new EventSearchCondition(null, START, START, null);
        EventSearchCondition fromOnly = new EventSearchCondition(null, START, null, null);
        EventSearchCondition toOnly = new EventSearchCondition(null, null, END, null);

        assertThat(exactPoint.hasScheduleCondition()).isTrue();
        assertThat(fromOnly.hasScheduleCondition()).isTrue();
        assertThat(toOnly.hasScheduleCondition()).isTrue();
    }

    @Test
    @DisplayName("기간과 판매 상태가 모두 없으면 hasScheduleCondition은 false를 반환한다")
    void returnsFalseForHasScheduleConditionWhenOnlyCategoryOrEmpty() {
        EventSearchCondition empty = new EventSearchCondition(null, null, null, null);
        EventSearchCondition categoryOnly = new EventSearchCondition(EventCategory.MUSICAL, null, null, null);
        EventSearchCondition statusOnly = new EventSearchCondition(null, null, null, ScheduleStatus.OPEN);

        assertThat(empty.hasScheduleCondition()).isFalse();
        assertThat(categoryOnly.hasScheduleCondition()).isFalse();
        assertThat(statusOnly.hasScheduleCondition()).isTrue();
    }
}
