package com.tiggle.core.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PageablesTest {

    @Test
    @DisplayName("페이지 크기가 상한 100을 초과하면 100으로 상한 보정한다")
    void normalizeClampsSizeExceedingMax() {
        Pageable normalized = Pageables.normalize(0, 150);

        assertThat(normalized.getPageNumber()).isZero();
        assertThat(normalized.getPageSize()).isEqualTo(100);
    }

    @Test
    @DisplayName("정렬 조건을 포함한 Pageable 정규화 시에도 크기 상한 100과 정렬을 유지한다")
    void normalizePreservesSortAndClampsSize() {
        Sort sort = Sort.by(Sort.Direction.DESC, "createdAt");
        Pageable normalized = Pageables.normalize(PageRequest.of(1, 200, sort));

        assertThat(normalized.getPageNumber()).isEqualTo(1);
        assertThat(normalized.getPageSize()).isEqualTo(100);
        assertThat(normalized.getSort()).isEqualTo(sort);
    }

    @Test
    @DisplayName("음수 페이지 번호를 요청하면 COMMON_INVALID_INPUT 예외를 발생시킨다")
    void normalizeRejectsNegativePage() {
        assertThatThrownBy(() -> Pageables.normalize(-1, 20))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(CommonErrorCode.INVALID_INPUT);
    }

    @Test
    @DisplayName("0 이하의 페이지 크기를 요청하면 COMMON_INVALID_INPUT 예외를 발생시킨다")
    void normalizeRejectsNonPositiveSize() {
        assertThatThrownBy(() -> Pageables.normalize(0, 0))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(CommonErrorCode.INVALID_INPUT);

        assertThatThrownBy(() -> Pageables.normalize(0, -10))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(CommonErrorCode.INVALID_INPUT);
    }
}
