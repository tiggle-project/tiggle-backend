package com.tiggle.core.organizer.domain;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import java.time.Instant;
import lombok.Builder;

/** 공개 행사 목록 동적 검색의 필터 조건을 표현하는 값 객체입니다. */
@Builder
public record EventSearchCondition(EventCategory category, Instant from, Instant to, ScheduleStatus status) {

    public EventSearchCondition {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "조회 시작 시각(from)은 종료 시각(to)보다 늦을 수 없습니다.");
        }
    }

    /** 회차 필터가 없는 조회에서 불필요한 EXISTS 서브쿼리를 생략하기 위해 회차 조건 지정 여부를 반환합니다. */
    public boolean hasScheduleCondition() {
        return from != null || to != null || status != null;
    }
}
