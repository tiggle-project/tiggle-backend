package com.tiggle.core.organizer.infrastructure;

import static com.tiggle.core.organizer.domain.QEvent.event;
import static com.tiggle.core.organizer.domain.QEventSchedule.eventSchedule;

import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.tiggle.core.common.error.BusinessException;
import com.tiggle.core.common.error.CommonErrorCode;
import com.tiggle.core.organizer.domain.Event;
import com.tiggle.core.organizer.domain.EventCategory;
import com.tiggle.core.organizer.domain.EventSearchCondition;
import com.tiggle.core.organizer.domain.EventSearchRepository;
import com.tiggle.core.organizer.domain.ScheduleStatus;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Repository;

/** QueryDSL을 사용해 공개 행사 목록을 동적 필터링하고 페이지네이션하는 인프라 구현체입니다. */
@Repository
@RequiredArgsConstructor
public class EventSearchRepositoryImpl implements EventSearchRepository {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<Event> search(EventSearchCondition condition, Pageable pageable) {
        BooleanExpression categoryPredicate = categoryEq(condition.category());
        BooleanExpression schedulePredicate = scheduleExists(condition);
        OrderSpecifier<?>[] orderSpecifiers = toOrderSpecifiers(pageable.getSort());

        List<Event> content = queryFactory
                .selectFrom(event)
                .where(categoryPredicate, schedulePredicate)
                .orderBy(orderSpecifiers)
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        JPAQuery<Long> countQuery =
                queryFactory.select(event.id.count()).from(event).where(categoryPredicate, schedulePredicate);

        return PageableExecutionUtils.getPage(content, pageable, () -> {
            Long total = countQuery.fetchOne();
            return total == null ? 0L : total;
        });
    }

    private BooleanExpression categoryEq(EventCategory category) {
        return category != null ? event.category.eq(category) : null;
    }

    private BooleanExpression scheduleExists(EventSearchCondition condition) {
        if (!condition.hasScheduleCondition()) {
            return null;
        }
        // 동일 회차 기준 매칭과 중복 행 방지를 동시에 보장하기 위해 기간과 상태 조건을 단일 EXISTS 서브쿼리로 묶습니다.
        return JPAExpressions.selectOne()
                .from(eventSchedule)
                .where(
                        eventSchedule.eventId.eq(event.id),
                        performanceAtGoe(condition.from()),
                        performanceAtLoe(condition.to()),
                        statusEq(condition.status()))
                .exists();
    }

    private BooleanExpression performanceAtGoe(Instant from) {
        return from != null ? eventSchedule.performanceAt.goe(from) : null;
    }

    private BooleanExpression performanceAtLoe(Instant to) {
        return to != null ? eventSchedule.performanceAt.loe(to) : null;
    }

    private BooleanExpression statusEq(ScheduleStatus status) {
        return status != null ? eventSchedule.status.eq(status) : null;
    }

    private OrderSpecifier<?>[] toOrderSpecifiers(Sort sort) {
        return sort.stream().map(this::toOrderSpecifier).toArray(OrderSpecifier<?>[]::new);
    }

    private OrderSpecifier<?> toOrderSpecifier(Sort.Order order) {
        Order direction = order.isAscending() ? Order.ASC : Order.DESC;
        return switch (order.getProperty()) {
            case "createdAt" -> new OrderSpecifier<>(direction, event.createdAt);
            case "title" -> new OrderSpecifier<>(direction, event.title);
            case "id" -> new OrderSpecifier<>(direction, event.id);
            default -> throw new BusinessException(CommonErrorCode.INVALID_INPUT, "허용되지 않은 정렬 필드입니다.");
        };
    }
}
