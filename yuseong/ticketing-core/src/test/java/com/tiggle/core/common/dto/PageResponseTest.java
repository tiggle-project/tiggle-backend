package com.tiggle.core.common.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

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
    @DisplayName("map 호출 시 페이지네이션 메타데이터는 유지되고 항목만 변환된다")
    void mapTransformsItemsWhilePreservingMetadata() {
        Page<Integer> page = new PageImpl<>(List.of(1, 2), PageRequest.of(1, 2), 5);
        PageResponse<Integer> source = PageResponse.from(page);

        PageResponse<String> mapped = source.map(value -> "item-" + value);

        assertThat(mapped.items()).containsExactly("item-1", "item-2");
        assertThat(mapped.page()).isEqualTo(1);
        assertThat(mapped.size()).isEqualTo(2);
        assertThat(mapped.totalElements()).isEqualTo(5);
        assertThat(mapped.totalPages()).isEqualTo(3);
        assertThat(mapped.hasNext()).isTrue();
    }

    @Test
    @DisplayName("emptyFrom 호출 시 빈 페이지의 메타데이터를 유지한 채 빈 목록 응답을 생성한다")
    void emptyFromPreservesMetadataForEmptyPage() {
        Page<Integer> emptyPage = new PageImpl<>(List.of(), PageRequest.of(3, 2), 5);

        PageResponse<String> response = PageResponse.emptyFrom(emptyPage);

        assertThat(response.items()).isEmpty();
        assertThat(response.page()).isEqualTo(3);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.hasNext()).isFalse();
    }

    @Test
    @DisplayName("emptyFrom에 비어 있지 않은 페이지를 전달하면 예외가 발생한다")
    void emptyFromThrowsWhenPageIsNotEmpty() {
        Page<Integer> nonEmptyPage = new PageImpl<>(List.of(1), PageRequest.of(0, 2), 1);

        assertThatThrownBy(() -> PageResponse.emptyFrom(nonEmptyPage))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("page must be empty");
    }

    @Test
    @DisplayName("emptyFrom에 null 페이지를 전달하면 NullPointerException이 발생한다")
    void emptyFromThrowsWhenPageIsNull() {
        assertThatThrownBy(() -> PageResponse.emptyFrom(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("page must not be null");
    }
}
