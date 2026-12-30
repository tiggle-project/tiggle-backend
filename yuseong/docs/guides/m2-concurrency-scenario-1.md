# M2 동시성 시나리오 1 실험 조건 및 불변식 검사 가이드 (개인 초안)

> 기준 마일스톤: [m2.md](../milestones/m2.md) | 작업 단위: [m2.md](../work-units/m2.md) | 테스트 시나리오: [m2.md](../test-scenarios/m2.md) | 이월 과제: [backlog.md](../backlog.md)

이 문서는 팀 공용 `loadtest/`의 시나리오 1 조건과 설정 키(`tiggle.reservation.lock-strategy` 초안)가 공식 확정되기 전까지, `yuseong/` 개인 구현에서 모든 동시성 제어 전략을 동일한 기준으로 검증하고 비교하기 위한 개인 초안 기준을 고정합니다. 팀 공용 기준이 확정되면 [backlog.md](../backlog.md)의 `BL-007` 절차에 따라 차이를 대조하고 동기화합니다.

## 1. 시나리오 1의 실험 조건

- **단일 좌석 경합(초과 판매의 집중 재현)**: 1개의 `AVAILABLE` 좌석에 서로 다른 구매자 50명이 `CountDownLatch`로 동시에 좌석 선점을 요청하며, 동일한 실험을 3회 반복합니다.
- **다중 좌석 교차 경합(교착 상태와 부분 선점의 검증)**: 2개의 `AVAILABLE` 좌석(좌석 1, 좌석 2)에 대해 구매자 A는 `[1, 2]` 순서로, 구매자 B는 `[2, 1]` 순서로 동시에 좌석 선점을 요청합니다.
- **데이터베이스의 트랜잭션 격리 수준**: PostgreSQL 기본값인 `READ COMMITTED`를 명시적으로 적용합니다.
- **동시성 전략의 설정 키(개인 초안)**: `tiggle.concurrency.strategy` 프로퍼티로 활성 전략을 선택합니다.
  - `NONE`: 동시성 제어가 없는 기준선 구현입니다(`U2`에서 초과 판매를 재현하고, `U5`의 `@Version` 도입 이후에도 비버전 업데이트 경로를 통해 기준선 재현을 유지합니다).
  - `PESSIMISTIC`: `seatId` 오름차순 `SELECT ... FOR UPDATE`와 트랜잭션 내부의 `SET LOCAL lock_timeout`(기본 `3s`)을 적용하는 비관적 락 전략입니다(`U4`에서 기본값으로 전환합니다).
  - `OPTIMISTIC`: `Seat`의 `@Version`과 최대 3회의 지수 백오프(`20ms` 시작) 및 지터 재시도를 적용하는 낙관적 락 전략입니다.
  - `REDISSON`: `rsv:lock:seat:{seatId}` 키를 `seatId` 오름차순으로 정렬해 `multiLock`을 획득(`waitTime = 3s`, `leaseTime = -1` 워치독)하는 분산 락 전략입니다.

## 2. 검증 계층의 분리

- **서비스 계층의 동시성 통합 테스트**: 단일 좌석 50건의 3회 반복 경합과 다중 좌석 교차 경합은 Testcontainers(PostgreSQL과 Redis) 위에서 애플리케이션 서비스를 직접 호출해 락과 트랜잭션 경계의 정합성을 빠르게 반복 검증합니다.
- **HTTP 계층의 계약 통합 테스트**: 락 대기 시간 초과(`RSV_SEAT_LOCK_TIMEOUT`)와 낙관적 락 재시도 소진(`RSV_SEAT_LOCK_CONFLICT`)이 `POST /api/v1/reservations`에서 RFC 9457 형식의 `409 Conflict`로 반환되는지 소규모 HTTP 통합 테스트로 분리해 검증합니다.

## 3. 3종 불변식 정의와 단일 원본 SQL (`BENCH-03`)

CLI 스크립트와 Java 통합 테스트가 조건이 어긋나지 않도록 단일 원본 SQL 파일([check-reservation-invariants.sql](../../scripts/sql/check-reservation-invariants.sql))을 함께 실행합니다. 쿼리는 각 불변식의 이름(`invariant_name`)과 위반 건수(`violation_count`)를 반환합니다.

- **`duplicate_active_reservation_seat`**: 동일한 좌석(`seat_id`)에 활성 예약(`PENDING` 또는 `CONFIRMED`)이 2건 이상 연결된 초과 판매 좌석 수를 검사합니다.
- **`orphan_locked_seat`**: 대응하는 활성 예약(`PENDING` 또는 `CONFIRMED`) 없이 `HELD`나 `SOLD` 상태로만 남아 있는 유령 좌석 수를 검사합니다.
- **`active_reservation_seat_status_mismatch`**: `PENDING` 예약에 연결된 좌석이 `HELD`가 아니거나, `CONFIRMED` 예약에 연결된 좌석이 `SOLD`가 아닌 상태 불일치 건수를 검사합니다.

## 4. 불변식 검사기의 실행 방법

### 로컬 데이터베이스의 CLI 실행

```bash
# 실행할 SQL 경로와 명령만 먼저 점검합니다.
./scripts/check-invariants.sh --dry-run

# 로컬 Docker Compose PostgreSQL에 대해 3종 불변식을 실행합니다.
task bench:check-invariants
```

- 호스트 환경에 `psql`이 설치되어 있으면 `.env` 또는 인자로 전달한 접속 정보로 직접 실행하고, 설치되어 있지 않으면 `docker compose --profile postgres exec -T postgres psql` 경로로 자동 전환해 실행합니다.
- 3종의 불변식 중 위반 건수가 1건 이상인 항목이 있으면 실패 항목을 표준 오류로 출력하고 종료 코드 `1`로 종료합니다.

### Java 통합 테스트에서의 호출

- `com.tiggle.core.reservation.support.ReservationInvariantChecker`가 동일한 [check-reservation-invariants.sql](../../scripts/sql/check-reservation-invariants.sql)을 읽어 `JdbcTemplate`으로 실행합니다.
- 각 동시성 테스트에서는 `assertNoViolations()`로 위반 0건을 단언하거나, `NONE` 초과 판매 재현 테스트에서는 `check()` 결과의 `duplicate_active_reservation_seat` 위반 건수가 1 이상임을 직접 검증합니다.

## 5. 전략별 기대 결과

- **`NONE` (초과 판매 재현)**: 단일 좌석 50건의 동시 요청에서 2건 이상의 예약이 생성되어 `duplicate_active_reservation_seat` 위반이 1건 이상 탐지됩니다.
- **`PESSIMISTIC`, `OPTIMISTIC`, `REDISSON` (제어 적용)**: 단일 좌석 50건의 3회 반복 경합에서 매 회차 성공 1건, 실패 49건, 초과 판매 0건, 3종 불변식 위반 0건을 유지하며, 다중 좌석 교차 경합(`[1, 2]` 대 `[2, 1]`)에서도 교착 상태와 부분 선점 없이 정확히 한 쪽만 2석을 선점합니다.
