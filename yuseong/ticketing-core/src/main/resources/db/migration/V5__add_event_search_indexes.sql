-- 중복 인덱스로 인한 쓰기 비용을 줄이기 위해 선두 컬럼이 동일한 복합 인덱스로 대체되는 단일 인덱스를 제거합니다.
DROP INDEX IF EXISTS idx_events_category;

CREATE INDEX idx_events_created_at_id
    ON events (created_at DESC, id DESC);

CREATE INDEX idx_events_category_created_at_id
    ON events (category, created_at DESC, id DESC);

CREATE INDEX idx_event_schedules_status_performance_at_event_id
    ON event_schedules (status, performance_at, event_id);

CREATE INDEX idx_event_schedules_event_id_status_performance_at
    ON event_schedules (event_id, status, performance_at);
