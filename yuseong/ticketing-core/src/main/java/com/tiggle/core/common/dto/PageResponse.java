package com.tiggle.core.common.dto;

import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Page;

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
}
