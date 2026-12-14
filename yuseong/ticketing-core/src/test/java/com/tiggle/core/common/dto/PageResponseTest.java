package com.tiggle.core.common.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PageResponseTest {

    @Test
    @DisplayName("Page 객체를 PageResponse로 변환하면 모든 페이지네이션 필드가 정확히 매핑된다")
    void fromMapsAllPaginationFields() {
        Page<String> page = new PageImpl<>(List.of("a", "b"), PageRequest.of(0, 2), 5);

        PageResponse<String> response = PageResponse.from(page);

        assertThat(response.items()).containsExactly("a", "b");
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.hasNext()).isTrue();
    }

    @Test
    @DisplayName("마지막 페이지에서는 hasNext가 false로 매핑된다")
    void fromMapsHasNextFalseOnLastPage() {
        Page<String> page = new PageImpl<>(List.of("e"), PageRequest.of(2, 2), 5);

        PageResponse<String> response = PageResponse.from(page);

        assertThat(response.page()).isEqualTo(2);
        assertThat(response.hasNext()).isFalse();
    }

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
