package com.tiggle.core.common.dto;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Spring Data의 Page 구현체를 노출하지 않고 API 응답으로 직렬화하기 위한 불변 페이지 DTO입니다. */
public record PageResponse<T>(List<T> items, int page, int size, long totalElements, int totalPages, boolean hasNext) {

    public PageResponse {
        Objects.requireNonNull(items, "items must not be null");
        items = List.copyOf(items);
    }

    public static <T> PageResponse<T> from(Page<T> page) {
        Objects.requireNonNull(page, "page must not be null");
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.hasNext());
    }

    /** 빈 페이지를 조기에 반환할 때 미실행 변환 람다 없이 페이지네이션 메타데이터만 유지하기 위해 빈 응답을 생성합니다. */
    public static <T> PageResponse<T> emptyFrom(Page<?> page) {
        Objects.requireNonNull(page, "page must not be null");
        if (!page.isEmpty()) {
            throw new IllegalArgumentException("page must be empty");
        }
        return new PageResponse<>(
                List.of(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.hasNext());
    }

    /** 페이지네이션 메타데이터를 유지한 채 항목 타입만 변환하기 위해 매핑 함수를 적용합니다. */
    public <R> PageResponse<R> map(Function<? super T, ? extends R> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        List<R> mappedItems = items.stream().<R>map(mapper).toList();
        return new PageResponse<>(mappedItems, page, size, totalElements, totalPages, hasNext);
    }
}
