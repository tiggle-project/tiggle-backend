# M1-2 공개 행사 동적 검색 PostgreSQL EXPLAIN ANALYZE 분석

> 작성일: 2026-12-17 | 대상 작업 단위: [m1-2.md](../work-units/m1-2.md) U5 (`EVT-01`) | 마이그레이션: [V4__create_organizer_tables.sql](../../ticketing-core/src/main/resources/db/migration/V4__create_organizer_tables.sql), [V5__add_event_search_indexes.sql](../../ticketing-core/src/main/resources/db/migration/V5__add_event_search_indexes.sql)

## 1. 측정 환경과 데이터 구성

- **엔진**: Testcontainers PostgreSQL `postgres:17-alpine`
- **데이터 규모**:
  - `events`: `10,000`건 (`CONCERT`, `MUSICAL`, `SPORTS`, `EXHIBITION`, `FESTIVAL`, `ETC` 6개 카테고리 균등 분포, `created_at` 1분 간격 분산)
  - `event_schedules`: `30,000`건 (행사당 3개 회차, `performance_at` 180일 범위 분산, `SCHEDULED`, `OPEN`, `CLOSED` 3개 상태 균등 분포)
- **사전 처리**: 대량 적재 직후 `VACUUM ANALYZE events`와 `VACUUM ANALYZE event_schedules`를 실행해 통계 정보와 Visibility Map을 최신화했습니다.
- **재현 시딩 SQL**:

```sql
INSERT INTO events (organizer_id, title, description, venue, category, version, created_at, updated_at)
SELECT
    (g % 50) + 1,
    '행사 ' || g,
    '설명 ' || g,
    '공연장 ' || (g % 20),
    (ARRAY['CONCERT','MUSICAL','SPORTS','EXHIBITION','FESTIVAL','ETC'])[(g % 6) + 1],
    0,
    TIMESTAMPTZ '2026-01-01 00:00:00+00' + (g * INTERVAL '1 minute'),
    TIMESTAMPTZ '2026-01-01 00:00:00+00' + (g * INTERVAL '1 minute')
FROM generate_series(1, 10000) AS g;

INSERT INTO event_schedules (event_id, performance_at, sales_open_at, sales_close_at, status, version, created_at, updated_at)
SELECT
    e.id,
    TIMESTAMPTZ '2026-06-01 00:00:00+00' + (((e.id * 3 + s) % 180) * INTERVAL '1 day'),
    TIMESTAMPTZ '2026-05-01 00:00:00+00',
    TIMESTAMPTZ '2026-05-31 00:00:00+00',
    (ARRAY['SCHEDULED','OPEN','CLOSED'])[((e.id + s) % 3) + 1],
    0,
    e.created_at,
    e.updated_at
FROM events e
CROSS JOIN generate_series(1, 3) AS s;

VACUUM ANALYZE events;
VACUUM ANALYZE event_schedules;
```

## 2. `V4` 기준 병목 진단과 `V5` 인덱스 설계

### `V4` 기준 확인된 병목

- **기본 정렬(`ORDER BY created_at DESC, id DESC`) 부재**: 조건 없는 목록 조회(`Q1`)는 `events` 10,000행을 전부 `Seq Scan`한 뒤 `top-N heapsort`를 수행했고, 카테고리 단독 조회(`Q2`)도 `idx_events_category`로 1,666행을 힙에서 모두 읽은 뒤 정렬했습니다.
- **회차 복합 조건(`status` + `performance_at`) 힙 필터링**: `event_schedules`에 `(status, performance_at)` 조합 인덱스가 없어 `idx_event_schedules_performance_at`으로 기간 내 5,177행을 힙(380블록)에서 모두 읽은 뒤 3,507행을 `Filter: (status = 'OPEN')`로 버렸습니다.
- **조기 종료(`LIMIT 20`) 미활용**: 정렬 인덱스와 `(event_id, status, performance_at)` 커버링 인덱스가 없어 `Q3`, `Q4` 모두 전체 매칭 건을 `Hash Semi Join`으로 수집한 뒤 정렬해야 했습니다.

### `V5__add_event_search_indexes.sql` 변경 내용

- `DROP INDEX idx_events_category`: 선두 컬럼이 동일한 `idx_events_category_created_at_id`가 완전히 대체하므로 중복 인덱스를 제거해 쓰기 비용을 줄였습니다.
- `CREATE INDEX idx_events_created_at_id ON events (created_at DESC, id DESC)`: 조건 없는 기본 정렬 조회와 `Nested Loop Semi Join` 조기 종료를 지원합니다.
- `CREATE INDEX idx_events_category_created_at_id ON events (category, created_at DESC, id DESC)`: 카테고리 필터와 기본 정렬을 단일 인덱스 스캔으로 처리하며 `COUNT` 쿼리에서는 `Index Only Scan`을 가능하게 합니다.
- `CREATE INDEX idx_event_schedules_status_performance_at_event_id ON event_schedules (status, performance_at, event_id)`: 기간과 상태 조건의 `COUNT` 쿼리 및 깊은 페이지 `Hash Semi Join`에서 힙 접근 없는 `Index Only Scan`을 지원합니다.
- `CREATE INDEX idx_event_schedules_event_id_status_performance_at ON event_schedules (event_id, status, performance_at)`: `events` 정렬 순서대로 `EXISTS`를 확인해 `LIMIT`만큼만 찾고 즉시 종료하는 `Nested Loop Semi Join`에서 `Index Only Scan`을 지원합니다.

## 3. 쿼리별 `V4` vs `V5` 실측 비교 요약

- **Q1 (조건 없음 + 기본 정렬, `LIMIT 20 OFFSET 0`)**:
  - `V4`: `Seq Scan` + `Sort` (`2.151 ms`, `shared hit=143`)
  - `V5`: `Index Scan` (`idx_events_created_at_id`, Sort 제거) (`0.027 ms`, `shared hit=3`) — 실행 시간 약 79.7배 단축, 버퍼 읽기 97.9% 감소
- **Q2 (카테고리 단독 + 기본 정렬, `LIMIT 20 OFFSET 0`)**:
  - `V4`: `Bitmap Heap Scan` (1,666행) + `Sort` (`0.534 ms`, `shared hit=146`)
  - `V5`: `Index Scan` (`idx_events_category_created_at_id`, Sort 제거) (`0.025 ms`, `shared hit=5`) — 실행 시간 약 21.4배 단축, 버퍼 읽기 96.6% 감소
- **Q3 (기간 + 상태 `EXISTS` + 기본 정렬, `LIMIT 20 OFFSET 0`)**:
  - `V4`: `Seq Scan` + `Bitmap Heap Scan` (3,507행 필터 제거) + `Hash Semi Join` + `Sort` (`2.134 ms`, `shared hit=531`)
  - `V5`: `Nested Loop Semi Join` (`idx_events_created_at_id` 91행 조기 종료 + `Index Only Scan`, `Heap Fetches: 0`, Sort 제거) (`0.103 ms`, `shared hit=187`) — 실행 시간 약 20.7배 단축, 버퍼 읽기 64.8% 감소
- **Q4 (카테고리 + 기간 + 상태 `EXISTS` + 기본 정렬, `LIMIT 20 OFFSET 0`)**:
  - `V4`: 양쪽 `Bitmap Heap Scan` + `Hash Semi Join` + `Sort` (`1.196 ms`, `shared hit=534`)
  - `V5`: `Nested Loop Semi Join` (`idx_events_category_created_at_id` 95행 조기 종료 + `Index Only Scan`, `Heap Fetches: 0`, Sort 제거) (`0.132 ms`, `shared hit=202`) — 실행 시간 약 9.1배 단축, 버퍼 읽기 62.2% 감소
- **Q5 (Q4 `COUNT(e.id)` 카운트 쿼리)**:
  - `V4`: 양쪽 `Bitmap Heap Scan` (`1.140 ms`, `shared hit=534`)
  - `V5`: 양쪽 `Index Only Scan` (`Heap Fetches: 0`) + `Hash Semi Join` (`0.514 ms`, `shared hit=34`) — 실행 시간 약 2.2배 단축, 버퍼 읽기 93.6% 감소
- **Q6 (Q4 5페이지 `LIMIT 20 OFFSET 80`)**:
  - `V4`: 양쪽 `Bitmap Heap Scan` + `Hash Semi Join` + `Sort` (`1.276 ms`, `shared hit=534`)
  - `V5`: `Bitmap Heap Scan` + `Index Only Scan` (`idx_event_schedules_status_performance_at_event_id`, `Heap Fetches: 0`) + `Hash Semi Join` + `Sort` (`0.748 ms`, `shared hit=176`) — 실행 시간 약 1.7배 단축, 버퍼 읽기 67.0% 감소

## 4. `EXPLAIN (ANALYZE, BUFFERS)` 실측 원문 발췌

### Q1: 조건 없음 + 기본 정렬 (`V4` → `V5`)

```text
-- V4
Limit  (cost=509.10..509.15 rows=20 width=34) (actual time=2.135..2.136 rows=20 loops=1)
  Buffers: shared hit=143
  ->  Sort  (cost=509.10..534.10 rows=10000 width=34) (actual time=2.133..2.134 rows=20 loops=1)
        Sort Key: created_at DESC, id DESC
        Sort Method: top-N heapsort  Memory: 27kB
        ->  Seq Scan on events e  (cost=0.00..243.00 rows=10000 width=34) (actual time=0.005..0.606 rows=10000 loops=1)
Execution Time: 2.151 ms

-- V5
Limit  (cost=0.29..1.82 rows=20 width=34) (actual time=0.013..0.016 rows=20 loops=1)
  Buffers: shared hit=3
  ->  Index Scan using idx_events_created_at_id on events e  (cost=0.29..766.66 rows=10000 width=34) (actual time=0.012..0.014 rows=20 loops=1)
        Buffers: shared hit=3
Execution Time: 0.027 ms
```

### Q4: 카테고리 + 기간 + 상태 복합 `EXISTS` (`V4` → `V5`)

```text
-- V4
Limit  (cost=785.04..785.09 rows=20 width=34) (actual time=1.140..1.142 rows=20 loops=1)
  Buffers: shared hit=534
  ->  Sort  (cost=785.04..785.79 rows=300 width=34) (actual time=1.139..1.141 rows=20 loops=1)
        Sort Key: e.created_at DESC, e.id DESC
        ->  Hash Semi Join  (cost=604.77..777.06 rows=300 width=34) (actual time=0.841..1.080 rows=334 loops=1)
              ->  Bitmap Heap Scan on events e (actual time=0.043..0.169 rows=1666 loops=1)
                    Buffers: shared hit=146
                    ->  Bitmap Index Scan on idx_events_category (rows=1666)
              ->  Hash (actual time=0.788..0.789 rows=1670 loops=1)
                    ->  Bitmap Heap Scan on event_schedules s (actual time=0.140..0.670 rows=1670 loops=1)
                          Filter: ((status)::text = 'OPEN'::text)
                          Rows Removed by Filter: 3507
                          Buffers: shared hit=388
                          ->  Bitmap Index Scan on idx_event_schedules_performance_at (rows=5177)
Execution Time: 1.196 ms

-- V5
Limit  (cost=0.57..136.31 rows=20 width=34) (actual time=0.022..0.111 rows=20 loops=1)
  Buffers: shared hit=202
  ->  Nested Loop Semi Join  (cost=0.57..2036.56 rows=300 width=34) (actual time=0.022..0.109 rows=20 loops=1)
        Buffers: shared hit=202
        ->  Index Scan using idx_events_category_created_at_id on events e (actual time=0.010..0.021 rows=95 loops=1)
              Index Cond: ((category)::text = 'CONCERT'::text)
              Buffers: shared hit=11
        ->  Index Only Scan using idx_event_schedules_event_id_status_performance_at on event_schedules s (actual time=0.001..0.001 rows=0 loops=95)
              Index Cond: ((event_id = e.id) AND (status = 'OPEN'::text) AND (performance_at >= '2026-07-01 00:00:00+00'::timestamptz) AND (performance_at <= '2026-07-31 23:59:59+00'::timestamptz))
              Heap Fetches: 0
              Buffers: shared hit=191
Execution Time: 0.132 ms
```

### Q5: 복합 조건 `COUNT(e.id)` (`V4` → `V5`)

```text
-- V4
Aggregate  (cost=777.81..777.82 rows=1 width=8) (actual time=1.084..1.085 rows=1 loops=1)
  Buffers: shared hit=534
  ->  Hash Semi Join (actual time=0.836..1.073 rows=334 loops=1)
        ->  Bitmap Heap Scan on events e (Buffers: shared hit=146)
        ->  Bitmap Heap Scan on event_schedules s (Rows Removed by Filter: 3507, Buffers: shared hit=388)
Execution Time: 1.140 ms

-- V5
Aggregate  (cost=225.99..226.00 rows=1 width=8) (actual time=0.482..0.483 rows=1 loops=1)
  Buffers: shared hit=34
  ->  Hash Semi Join  (cost=123.63..225.24 rows=300 width=8) (actual time=0.269..0.471 rows=334 loops=1)
        Buffers: shared hit=34
        ->  Index Only Scan using idx_events_category_created_at_id on events e (Heap Fetches: 0, Buffers: shared hit=17)
        ->  Index Only Scan using idx_event_schedules_status_performance_at_event_id on event_schedules s (Heap Fetches: 0, Buffers: shared hit=17)
Execution Time: 0.514 ms
```

## 5. 결론과 후속 시사점

- `EXISTS` 서브쿼리는 PostgreSQL 플래너가 `Semi Join`으로 자동 변환하므로, `LIMIT`이 작은 앞 페이지(`Q3`, `Q4`)에서는 `Nested Loop Semi Join`으로 조기 종료하고 전체 집계(`Q5`)나 깊은 페이지(`Q6`)에서는 `Hash Semi Join` + `Index Only Scan`으로 자동 전환되는 장점이 확인되었습니다.
- `V5`의 4개 복합 인덱스가 모두 실제 실행 계획에서 유휴 없이 활용되었으며, 향후 데이터가 수십만 건 이상으로 커지거나 깊은 `OFFSET` 페이지네이션 부하가 커질 경우 커서 기반 페이지네이션이나 검색 전용 엔진(M8 `SRCH-01`) 도입을 검토할 수 있습니다.
