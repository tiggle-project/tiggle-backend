# ADR-006: 예약 상태 전이 모델, 애그리게이트 매핑 및 도메인 경계 결정

- **상태**: Accepted
- **작성일**: 2026-12-26
- **관련 범위**: M1-3 `reservation` 도메인(`RSV-01`에서 `RSV-03`까지, `V7`), `auth` 도메인 회원 탈퇴 검사(`AUTH-05`, `BL-001`), M3-1 선점 만료(`RSV-04`) 및 M3-3 결제 확정과 환불 후 취소(`RSV-05`, `PAY-04`)

## 1. 배경 (Context)

M1-3에서 `reservation` 도메인의 데이터베이스 스키마(`V7`)와 핵심 엔티티를 처음 구축하면서, 이후 마일스톤(M2 동시성 제어, M3-1 만료 스위퍼, M3-3 결제 승인과 환불)까지 흔들리지 않는 도메인 기준선을 먼저 확정할 필요가 있었습니다.

구체적으로는 네 가지 설계 쟁점을 일관된 원칙으로 정리해야 했습니다.

- **예약 상태 전이와 시각 경계 규칙**: M1-3에서는 결제 전 좌석 선점과 취소만 제공하지만, M3-1의 자동 만료와 M3-3의 결제 확정 및 환불 후 취소까지 상태 전이가 이어집니다. 특히 M1-3에는 자동 만료 스위퍼가 없으므로 만료 시각이 지난 `PENDING` 예약을 수동 취소할 수 있어야 하면서도, 향후 조기 만료나 만료 후 결제 확정은 도메인 계층에서 안전하게 차단해야 했습니다.
- **애그리게이트 매핑과 스냅샷 보존**: 기존 `organizer` 도메인은 `Event`, `EventSchedule`, `SeatGrade`, `Seat` 사이에 JPA 연관 매핑 없이 ID 간접 참조만 사용했습니다. `Reservation`과 `ReservationSeat`에도 같은 간접 참조 방식을 따를지, 아니면 애그리게이트 루트 양방향 매핑을 선택할지 명확한 기준이 필요했습니다. 또한 취소나 만료 이후 같은 좌석을 다시 예매할 수 있어야 하고, 사후에 회차나 등급 정보가 바뀌더라도 과거 예매 내역이 변질되지 않아야 합니다.
- **확장 가능한 `V7` 스키마와 인덱스**: M3 단계에서 상태별 전이 시각과 예약 행 단위의 낙관적 락 경합 방지가 필요해지므로, 지금 테이블을 어떻게 설계해야 불필요한 `ALTER TABLE`과 인덱스 비대화를 막을 수 있는지 결정해야 했습니다.
- **회원 탈퇴 시 진행 중 예약 검사의 도메인 경계 (`BL-001`)**: `reservation`은 회원의 존재와 권한에 기반해 `auth.api`를 참조하는 구조입니다. 만약 `AUTH-05` 회원 탈퇴 검사를 위해 `auth`가 다시 `reservation.api`를 호출하면 `auth <-> reservation` 순환 참조가 발생해 `DomainBoundaryArchTest`의 순환 참조 금지 규칙을 위반하게 됩니다.

## 2. 결정 (Decision)

### 2.1 예약 상태 전이도와 시각 경계 규칙

`ReservationStatus`는 `PENDING`, `CONFIRMED`, `EXPIRED`, `CANCELED` 네 가지 상태로 구성하며, 전체 상태 전이 모델은 아래와 같습니다.

```mermaid
stateDiagram-v2
    [*] --> PENDING: "좌석 선점 생성 (expiresAt = now + holdDuration)"
    PENDING --> CANCELED: "cancel(now) - 결제 전 수동 취소"
    PENDING --> EXPIRED: "expire(now) - 만료 시각 도래 (now >= expiresAt)"
    PENDING --> CONFIRMED: "confirm(now) - 결제 승인 확정 (now < expiresAt)"
    CONFIRMED --> CANCELED: "cancelAfterRefund(now) - 환불 완료 후 취소 (M3-3)"
    EXPIRED --> [*]
    CANCELED --> [*]
```

- **생성 불변식 (`Reservation.create`)**: 초기 상태는 항상 `PENDING`입니다. 좌석 스냅샷 목록은 `1`석 이상이고 호출자가 전달한 `maxSeats`(미지정 시 기본값 `4`) 이하여야 하며, 같은 예약 안에 중복된 `seatId`가 없어야 합니다. 또한 `expiresAt`은 생성 기준 시각(`now`)보다 반드시 이후(`expiresAt > now`)여야 하며, `totalAmount`는 포함된 모든 좌석 가격의 합계(`long`, `BIGINT`)로 계산합니다.
- **결제 전 취소 (`cancel(Instant now)`)**: 현재 상태가 `PENDING`인지만 검사해 `CANCELED`로 전이하고 `canceledAt`에 `now`를 기록합니다. M1-3에는 자동 만료 스위퍼가 없으므로 `expiresAt`이 지났더라도 `PENDING` 상태라면 수동 취소로 좌석을 해제할 수 있게 허용합니다. `CANCELED`, `EXPIRED`, `CONFIRMED` 상태에서의 호출은 모두 `409 Conflict`(`RSV_CANCEL_NOT_ALLOWED`)로 거절합니다.
- **선점 만료 (`expire(Instant now)`)**: 현재 상태가 `PENDING`이고 `!now.isBefore(this.expiresAt)`(`now >= expiresAt`)일 때만 `EXPIRED`로 전이하고 `expiredAt`에 `now`를 기록합니다. 상태가 `PENDING`이 아니거나 마감 시각 전(`now < expiresAt`)에 호출되면 `409 Conflict`(`RSV_INVALID_STATUS_TRANSITION`)로 거절해 조기 만료를 차단합니다.
- **결제 확정 (`confirm(Instant now)`)**: 현재 상태가 `PENDING`이고 `now.isBefore(this.expiresAt)`(`now < expiresAt`)일 때만 `CONFIRMED`로 전이하고 `confirmedAt`에 `now`를 기록합니다. 이미 `EXPIRED` 상태이거나 `PENDING`이지만 `now >= expiresAt`인 경우 `409 Conflict`(`RSV_EXPIRED`)로 거절해 스위퍼 지연 구간에서도 만료된 선점이 확정되지 않도록 방어합니다(`ADR-005`의 실시간 서버 시각 검증 철학과 일관). `CANCELED`나 `CONFIRMED` 상태에서의 호출은 `409 Conflict`(`RSV_INVALID_STATUS_TRANSITION`)로 거절합니다.
- **환불 후 취소의 메서드 분리 (M3-3 예정)**: `CONFIRMED`에서 `CANCELED`로 넘어가는 흐름은 `cancel(now)`에 합치지 않고, M3-3에서 환불 도메인과 연동할 때 별도 메서드(예: `cancelAfterRefund(Instant now)`)로 추가합니다. 이를 통해 결제 완료된 예약이 환불 절차 없이 결제 전 취소 경로로 잘못 취소되는 사고를 구조적으로 방지합니다.

### 2.2 `Reservation`과 `ReservationSeat`의 양방향 애그리게이트 매핑과 스냅샷 보존

도메인 간에는 `architecture.md`의 원칙에 따라 JPA 직접 연관을 금지하고 `memberId`, `scheduleId`, `seatId`를 외래 키 없는 `BIGINT` 간접 참조로 유지합니다. 반면 같은 `reservation` 도메인 내부의 `Reservation`과 `ReservationSeat` 사이에는 아래와 같은 구조적 차이 때문에 `organizer` 도메인과 달리 애그리게이트 루트 양방향 매핑을 선택합니다.

- **`organizer` 도메인과의 차이점**: `organizer`에서는 하나의 `EventSchedule` 아래에 최대 20,000개의 `Seat`가 매달리며, 행사와 회차와 등급과 좌석이 각각 독립된 API와 트랜잭션으로 생성되고 수정됩니다. 이런 대규모 독립 생명주기 구조에 `@OneToMany`를 두면 의도치 않은 대량 로딩과 변경 감지 비용이 치명적이므로 ID 간접 참조가 적합합니다. 반면 `Reservation` 하나에는 `1`석에서 `4`석의 소규모 `ReservationSeat`만 붙고, `ReservationSeat`는 `Reservation` 없이 단독으로 존재하거나 수정될 수 없는 완전히 종속된 생명주기를 가집니다.
- **양방향 매핑 채택 이유**: `Reservation`이 `@OneToMany(mappedBy = "reservation", cascade = CascadeType.ALL, orphanRemoval = true)`로 `List<ReservationSeat>`를 소유하고, `ReservationSeat`가 `@ManyToOne(fetch = FetchType.LAZY)`로 `reservation_id` 연관관계의 주인이 됩니다. 이를 통해 예약 생성 시 좌석 수, 중복 좌석 여부, 총 금액 불변식을 `Reservation` 안으로 응집하고 `reservationRepository.save(reservation)` 한 번으로 두 테이블을 원자적으로 영속화할 수 있습니다. 또한 단방향 `@OneToMany`와 `@JoinColumn`을 쓸 때 Hibernate가 자식 행마다 추가로 발행하는 `UPDATE` 쿼리를 피하고 `reservation_id NOT NULL` 제약도 깔끔하게 지킬 수 있습니다.
- **양방향 매핑의 부작용 방지 장치**: `Reservation.getSeats()`는 `Collections.unmodifiableList(...)`로 읽기 전용 뷰만 반환해 외부 컬렉션 변조를 막고, `ReservationSeat` 생성은 같은 패키지 내부로 제한합니다. 예약 목록 조회(`RSV-02`)에서는 자식 컬렉션에 접근하지 않고, 예약 상세 조회에서는 `JOIN FETCH`나 `@EntityGraph` 기반의 `findWithSeatsById`로 한 번에 읽어 N+1 쿼리를 차단합니다.
- **스냅샷 보존과 재예매 허용**: `reservation_seats`에 예매 시점의 `section`, `row_label`, `seat_number`, `seat_grade_name`, `price`를 함께 저장해 추후 행사나 등급 변경이 과거 예약 내역에 영향을 주지 않도록 합니다. 같은 예약 안의 중복 좌석은 `uq_reservation_seats_reservation_seat (reservation_id, seat_id)`로 차단하되, 취소나 만료 이후 같은 좌석을 다시 예매할 수 있어야 하므로 `seat_id` 단독 유니크 제약은 두지 않습니다.

### 2.3 `V7` 스키마의 상태 시각 3종, 낙관적 락 `version` 및 부분 인덱스

- **상태 전이 시각 3종과 `@Version` 선반영**: `reservations` 테이블에 `confirmed_at`, `expired_at`, `canceled_at`(모두 nullable `TIMESTAMPTZ`)과 `version BIGINT NOT NULL DEFAULT 0`(`@Version`)을 `V7`부터 포함합니다. 이를 통해 `confirm(now)`과 `expire(now)`가 즉시 자신의 전이 시각을 기록할 수 있고, 향후 M3-1 만료 스위퍼와 M3-3 결제 확정 및 취소 요청이 같은 예약 행에서 경합할 때 별도 스키마 변경 없이 낙관적 락으로 상태 덮어쓰기를 방지합니다. M1-3의 좌석 동시성 제어 미적용 원칙은 `seats` 테이블에 그대로 유지합니다.
- **조회 패턴별 인덱스와 만료용 부분 인덱스**:
  - `idx_reservations_member_id_created_at_id (member_id, created_at DESC, id DESC)`: 구매자별 내 예약 목록의 최신순 페이지네이션(`RSV-02`)을 지원합니다.
  - `idx_reservations_member_id_status_created_at_id (member_id, status, created_at DESC, id DESC)`: 구매자별 상태 필터 조회(`RSV-02`)와 회원 탈퇴 시 진행 중 예약 존재 검사(`AUTH-05`)를 함께 지원합니다.
  - `idx_reservations_pending_expires_at ON reservations (expires_at) WHERE status = 'PENDING'`: 시간이 지나 `CONFIRMED`, `CANCELED`, `EXPIRED` 예약 이력이 대량으로 누적되어도 M3-1 만료 스위퍼용 인덱스는 소수의 `PENDING` 행만 담아 작고 빠르게 유지합니다.

### 2.4 회원 탈퇴 진행 중 예약 검사를 위한 `MemberWithdrawalGuard` 포트 경계 (`BL-001`)

- `auth` 도메인이 다른 도메인에 의존하지 않는 순수 기반 도메인으로 남도록, `com.tiggle.core.auth.api`에 `MemberWithdrawalGuard` 포트 인터페이스를 정의하고 `MemberService.withdrawMe`가 주입받은 모든 구현체를 실행합니다(`U7`에서 구현 완료).
- `reservation` 도메인이 `MemberWithdrawalGuard`를 구현해 해당 회원의 DB `status`가 `PENDING` 또는 `CONFIRMED`인 예약이 하나라도 존재하면 `409 Conflict`(`RSV_ACTIVE_RESERVATION_EXISTS`)로 탈퇴를 거절합니다.
- 이로써 의존 방향은 `organizer -> auth.api`, `reservation -> auth.api`, `reservation -> organizer.api`의 단방향 비순환 그래프로 유지되며 `DomainBoundaryArchTest`의 도메인 간 순환 참조 금지 규칙을 지킵니다.

## 3. 검토한 대안 (Alternatives Considered)

1. **`organizer` 도메인과 동일하게 `ReservationSeat`를 완전 ID 간접 참조로 구성하는 방안**
   - 장점: 프로젝트 내 모든 도메인의 엔티티 매핑 스타일이 ID 간접 참조로 완전히 통일되며, 컬렉션 지연 로딩으로 인한 실수 가능성을 구조적으로 제거합니다.
   - 기각 이유: 예약 1건을 저장할 때 `Reservation`을 먼저 저장해 식별자를 확보한 뒤 서비스 계층에서 `ReservationSeat`를 따로 생성해 저장해야 하므로, 애그리게이트 생성 불변식과 원자적 저장 책임이 서비스 계층으로 분산됩니다.
2. **`Reservation`에 단방향 `@OneToMany`와 `@JoinColumn`을 사용하는 방안**
   - 장점: `ReservationSeat`가 부모 `Reservation` 참조를 갖지 않아 객체 그래프가 단방향으로 단순해집니다.
   - 기각 이유: Hibernate가 자식 행을 먼저 `INSERT`한 뒤 `reservation_id`를 갱신하는 추가 `UPDATE` 쿼리를 좌석 수만큼 발행하며, `reservation_id NOT NULL` 제약과도 매끄럽게 맞물리지 않습니다.
3. **`cancel(now)` 하나로 결제 전 취소와 환불 후 취소를 함께 처리하거나, `confirm`과 `expire`를 M3로 미루는 방안**
   - 장점: 당장 M1-3 API가 호출하지 않는 메서드를 줄이거나 취소 진입점을 하나로 단순화할 수 있습니다.
   - 기각 이유: `cancel(now)`가 `CONFIRMED`를 허용하면 M1-3의 `409 Conflict` 정책에 위배되고 환불 없는 취소 버그 위험이 커집니다. 반대로 `confirm`과 `expire`를 생략하면 `U3`, `U6`, `U7` 테스트에서 `EXPIRED`나 `CONFIRMED` 상태를 만들 때 리플렉션이나 네이티브 SQL 우회가 필요해집니다.
4. **`auth` 도메인이 `reservation.api`를 직접 주입받아 진행 중 예약을 조회하는 방안**
   - 장점: 별도의 가드 포트 인터페이스를 만들지 않고 직관적으로 `reservation`의 조회 API를 호출할 수 있습니다.
   - 기각 이유: `reservation`이 이미 `auth.api`에 의존하는 상황에서 `auth -> reservation.api` 의존이 생기면 도메인 간 순환 참조가 발생해 `DomainBoundaryArchTest`를 위반하며, 향후 `auth`와 `reservation`의 모듈 분리도 어려워집니다.
5. **만료 스위퍼용 인덱스로 일반 복합 인덱스 `(status, expires_at)`을 사용하는 방안**
   - 장점: 표준 SQL에 가까워 특정 데이터베이스 기능에 덜 의존적입니다.
   - 기각 이유: 예약 테이블은 시간이 갈수록 `CONFIRMED`, `CANCELED`, `EXPIRED` 상태의 과거 데이터가 대부분을 차지하므로, 전체 행을 색인하면 쓰기 비용과 인덱스 크기가 계속 증가합니다. 이 프로젝트는 PostgreSQL을 고정 대상으로 사용하며 `V2__create_members.sql`에서도 이미 부분 인덱스를 표준 패턴으로 채택하고 있습니다.

## 4. 결과 및 트레이드오프 (Consequences)

- **장점**:
  - `Reservation` 애그리게이트가 좌석 수, 중복 좌석, 총 금액, 상태 전이 및 시각 경계 불변식을 한곳에 응집해 도메인 모델의 신뢰도가 높아집니다.
  - `V7` 스키마가 M1-3 조회와 취소는 물론 M3-1 만료 스위퍼와 M3-3 결제 확정 및 낙관적 락 경합 방지까지 별도 스키마 변경 없이 수용합니다.
  - `MemberWithdrawalGuard` 포트를 통해 `auth`와 `reservation` 사이의 순환 참조 없이 `AUTH-05` 탈퇴 검사를 깔끔하게 확장할 수 있습니다.
- **단점 및 완화 방안**:
  - `Reservation`이 `@OneToMany` 컬렉션을 가지므로 목록 조회에서 실수로 `getSeats()`를 호출하면 N+1 쿼리가 발생할 수 있습니다. `U5` 목록 조회 서비스에서는 예약 본체 필드만 읽거나 요약 조회를 사용하고, 상세 조회에서는 `findWithSeatsById`로 한 번에 조회하도록 테스트와 코드 리뷰에서 강제합니다.
  - M1-3 시점에는 `confirmed_at`과 `expired_at` 컬럼이 실제 API 호출에서는 `null`로 유지됩니다. 이는 M3-1과 M3-3의 상태 전이를 대비한 의도적인 선반영이며, 단위 테스트와 저장소 통합 테스트에서 각 상태 전이 시 정상 기록됨을 검증합니다.
