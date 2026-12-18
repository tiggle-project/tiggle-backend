package com.tiggle.core.organizer.application;

import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Sort;

/** 행사 목록 조회(주최자 내 행사 목록 및 공개 행사 검색)의 정렬 파라미터를 화이트리스트 기준으로 검증하고 결정적 Sort로 변환합니다. */
public final class EventSortParser {

    private static final Set<String> ALLOWED_FIELDS = Set.of("createdAt", "title", "id");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private EventSortParser() {}

    /**
     * 행사 목록 조회의 정렬 조건을 화이트리스트 기준으로 안전하게 적용하기 위해 정렬 문자열({@code field} 또는 {@code field,direction})을 파싱합니다.
     *
     * <p>값이 비어 있으면 {@code createdAt DESC, id DESC}를 반환하고, {@code id} 외 필드가 지정되면
     * 페이지 간 순서를 고정하기 위해 보조 정렬 {@code id DESC}를 덧붙입니다.
     */
    public static Sort parse(String sort) {
        if (sort == null || sort.isBlank()) {
            return DEFAULT_SORT;
        }

        String[] tokens = sort.trim().split(",", -1);
        if (tokens.length > 2) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "정렬 형식이 올바르지 않습니다.");
        }

        String field = tokens[0].trim();
        if (!ALLOWED_FIELDS.contains(field)) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT, "허용되지 않은 정렬 필드입니다.");
        }

        Sort.Direction direction = parseDirection(tokens);
        Sort.Order primaryOrder = new Sort.Order(direction, field);
        if ("id".equals(field)) {
            return Sort.by(primaryOrder);
        }
        return Sort.by(primaryOrder, Sort.Order.desc("id"));
    }

    private static Sort.Direction parseDirection(String[] tokens) {
        if (tokens.length == 1) {
            return Sort.Direction.ASC;
        }
        String rawDirection = tokens[1].trim().toLowerCase(Locale.ROOT);
        return switch (rawDirection) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw new BusinessException(CommonErrorCode.INVALID_INPUT, "정렬 방향은 asc 또는 desc만 허용됩니다.");
        };
    }
}
