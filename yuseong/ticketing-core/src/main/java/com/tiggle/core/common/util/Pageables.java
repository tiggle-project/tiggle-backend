package com.tiggle.core.common.util;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** 페이지 크기 상한(100)을 강제하고 잘못된 페이지 요청을 차단하기 위해 정규화를 제공합니다. */
public final class Pageables {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private Pageables() {}

    public static Pageable normalize(int page, int size) {
        return normalize(page, size, Sort.unsorted());
    }

    public static Pageable normalize(int page, int size, Sort sort) {
        if (page < 0) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "페이지 번호는 0 이상이어야 합니다.");
        }
        if (size <= 0) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "페이지 크기는 1 이상이어야 합니다.");
        }
        int boundedSize = Math.min(size, MAX_SIZE);
        Sort resolvedSort = sort == null ? Sort.unsorted() : sort;
        return PageRequest.of(page, boundedSize, resolvedSort);
    }

    public static Pageable normalize(Pageable pageable) {
        if (pageable == null) {
            return PageRequest.of(DEFAULT_PAGE, DEFAULT_SIZE);
        }
        if (pageable.isUnpaged()) {
            return pageable;
        }
        return normalize(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());
    }
}
