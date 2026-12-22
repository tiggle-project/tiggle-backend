-- 다중 인스턴스 환경에서 스케줄러 중복 실행을 방지하기 위해 PostgreSQL JDBC ShedLock 잠금 테이블을 생성합니다.
CREATE TABLE shedlock (
    name VARCHAR(64) NOT NULL,
    lock_until TIMESTAMPTZ NOT NULL,
    locked_at TIMESTAMPTZ NOT NULL,
    locked_by VARCHAR(255) NOT NULL,
    CONSTRAINT pk_shedlock PRIMARY KEY (name)
);
