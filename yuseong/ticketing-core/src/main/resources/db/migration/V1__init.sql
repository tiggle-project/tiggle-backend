-- M0 스파이크 초기 기준선 마이그레이션입니다.
-- 도메인 테이블은 M1에서 추가하며, 여기서는 Flyway 파이프라인과 flyway_schema_history 적용 여부만 검증합니다.
CREATE SCHEMA IF NOT EXISTS public;
