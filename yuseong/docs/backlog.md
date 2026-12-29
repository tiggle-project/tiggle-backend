# 마일스톤 간 이월 과제 백로그

> 최종 갱신: 2026-12-28. 이전 마일스톤에서 의도적으로 후속 단계에 넘긴 기능 연결, 성능 측정, 품질 정비 및 정책 동기화 과제를 추적하는 단일 문서입니다. 새 마일스톤이나 이슈의 작업 단위 계획을 수립할 때 [work-unit-guide.md](harness/work-unit-guide.md) 절차에 따라 현재 단계에 해당하는 이월 과제를 먼저 확인하고 작업 단위에 반영합니다.

## 상태 범례

- `open`: 아직 대상 마일스톤이나 조건에 도달하지 않아 대기 중인 과제입니다.
- `in_progress`: 현재 진행 중인 마일스톤의 작업 단위에 편입된 과제입니다.
- `done`: 구현과 검증을 마치고 반영을 완료한 과제입니다.

## 대상 마일스톤별 이월 과제

### M1-3 좌석 조회와 예약

- **BL-001 (`done`)**: `AUTH-05` 회원 탈퇴 시 진행 중 예약 검사 연결
  - **출처**: [handoff-m1-1.md](handoff/handoff-m1-1.md) (M1-1 U7), [m1-3.md](work-units/m1-3.md) (M1-3 U7 편입)
  - **배경과 내용**: M1-1 시점에는 예약 도메인이 아직 없어 회원 탈퇴 시 진행 중 예약 존재 여부 검사를 연결하지 못했습니다. 도메인 간 순환 참조를 막기 위해 `auth.api`에 `MemberWithdrawalGuard` 포트를 두고 `reservation` 도메인이 이를 구현해 DB 상태가 `PENDING` 또는 `CONFIRMED`인 예약이 있는 회원의 탈퇴를 거절(`409`, `RSV_ACTIVE_RESERVATION_EXISTS`)하도록 M1-3 U7에서 연결했습니다.
  - **완료 조건**: 진행 중 예약이 있을 때 탈퇴 거절(`409`)과 없을 때 정상 탈퇴를 확인하는 통합 테스트가 통과합니다. (반영 완료)

- **BL-009 (`done`)**: 예매 및 대기열 진입 시 서버 시각 기준 실시간 검증과 주최자 수정 제한 동기화
  - **출처**: [ADR-005-schedule-transition-batch-loop-and-realtime-time-validation.md](adr/ADR-005-schedule-transition-batch-loop-and-realtime-time-validation.md), [handoff-m1-2.md](handoff/handoff-m1-2.md), [m1-3.md](work-units/m1-3.md) (M1-3 U1, U2, U4 편입)
  - **배경과 내용**: 정각 20:00:00에 스케줄러가 DB의 `status` 컬럼을 `OPEN`으로 커밋하기 전의 짧은 틈(수백 밀리초~수 초)에서도 예매와 대기열 진입이 0초 지연으로 동작해야 합니다. M1-3에서 예매 진입(및 추후 대기열 진입) 시 클라이언트 시각이 아닌 서버 수신 시각(`Clock.instant()`) 기준으로 `status != CLOSED && salesOpenAt <= now < salesCloseAt`이면 통과시키고, 정각 락 경합을 피하기 위해 DB `status` 갱신은 스케줄러에 위임합니다. 아울러 정각 새로고침 시 버튼 활성화를 위해 행사 상세 조회 응답의 유효 상태(`effectiveStatus(now)`) 계산을 함께 검토하고, 정각 직후 수정과 예매의 충돌을 막기 위해 `OrganizerScheduleService.replaceSeatLayout`과 `OrganizerEventCommandService.updateEvent`의 제한 조건에도 `salesOpenAt <= now` 차단을 동기화합니다.
  - **완료 조건**: 정각 직후 아직 DB `status`가 `SCHEDULED`인 회차에서 서버 시각 기준으로 예매가 허용되고, 오픈 시각 이전 요청과 마감 시각 이후 요청은 거절되며, 오픈 시각이 도래한 `SCHEDULED` 회차의 좌석 배치 교체와 행사 수정이 차단되는 단위 및 통합 테스트가 통과합니다. (`U1`, `U2`, `U4` 반영 완료)

### M2 동시성 1차 및 M4 성능 측정

- **BL-002 (`open`)**: `JwtAuthenticationFilter` 매 요청 DB 조회 병목 측정 및 Redis 캐시 전환 검토
  - **출처**: [handoff-m1-1.md](handoff/handoff-m1-1.md) (M1-1 U4, U12), [ADR-001-token-storage-and-blacklist.md](adr/ADR-001-token-storage-and-blacklist.md) 4절
  - **배경과 내용**: 권한 변경과 탈퇴 즉시 반영을 위해 인증 필터가 매 요청마다 `MemberRepository.findById` PK 단건 조회를 수행합니다. 부하 테스트 단계에서 병목 여부를 실측하고, 기준을 초과하면 `ADR-001` 4절의 `auth:member-state:{memberId}` Cache-Aside 및 `MGET` 1회 통합 조회 설계로 전환합니다.
  - **완료 조건**: 부하 테스트 실측 수치를 기록하고, 유지 또는 Redis 캐시 전환 결과를 ADR에 갱신합니다.

- **BL-008 (`open`)**: `OrganizerScheduleService.replaceSeatLayout` 대량 좌석 등록 성능 측정 및 Bulk Insert 전환 검토
  - **출처**: [OrganizerScheduleService.java](../ticketing-core/src/main/java/com/tiggle/core/organizer/application/OrganizerScheduleService.java), [Seat.java](../ticketing-core/src/main/java/com/tiggle/core/organizer/domain/Seat.java)
  - **배경과 내용**: `Seat` 엔티티가 `GenerationType.IDENTITY` 전략을 사용하므로 Hibernate의 JDBC Batch Insert가 비활성화되어, `seatRepository.saveAll` 호출 시 좌석 수만큼 단건 `INSERT` 쿼리가 실행됩니다. 좌석 등급(`SeatGrade`)은 건수가 적어 JPA `saveAll`을 유지하되, 대규모 공연장(1,000석, 5,000석, 10,000석 이상) 기준으로 `seatRepository.saveAll`의 응답 시간과 쿼리 수를 실측하고, 병목이 확인되면 `JdbcTemplate.batchUpdate`와 `rewriteBatchedStatements=true` 기반 Bulk Insert로 전환을 검토합니다.
  - **완료 조건**: 규모별(1,000석, 5,000석, 10,000석 등) 좌석 일괄 등록 성능 실측 결과를 기록하고, 유지 또는 Bulk Insert 전환 전후 비교 수치를 문서화합니다.

- **BL-010 (`open`)**: 주최자 내 행사 목록 조회(`ORG-02`) 복합 인덱스 실측 및 `V7` 이상 마이그레이션 검토
  - **출처**: PR `#6` 코드 리뷰 `P4`, [EventRepository.java](../ticketing-core/src/main/java/com/tiggle/core/organizer/domain/EventRepository.java), [OrganizerEventQueryService.java](../ticketing-core/src/main/java/com/tiggle/core/organizer/application/OrganizerEventQueryService.java)
  - **배경과 내용**: 주최자 내 행사 목록 조회(`GET /api/v1/organizer/events`)는 `WHERE organizer_id = ?` 조건과 기본 정렬 `ORDER BY created_at DESC, id DESC`를 실행하지만, 현재 `events` 테이블에는 단일 컬럼 인덱스 `idx_events_organizer_id (organizer_id)`만 남아 있어 기본 목록 조회 시 별도의 정렬 단계가 필요합니다. 대량 행사 데이터를 시딩한 환경에서 `EXPLAIN (ANALYZE, BUFFERS)`로 실제 정렬 비용을 측정하고, 병목이 확인되면 `V7` 이상 Flyway 마이그레이션으로 `(organizer_id, created_at DESC, id DESC)` 복합 인덱스를 추가하면서 선두 컬럼이 겹치는 기존 `idx_events_organizer_id`를 제거하는 방안을 검토합니다.
  - **완료 조건**: 대량 데이터 기준 `EXPLAIN (ANALYZE, BUFFERS)` 전후 실행 계획과 실측 수치를 문서화하고, 현행 유지 또는 복합 인덱스 마이그레이션 반영 결과를 기록합니다.

- **BL-013 (`open`)**: `BenchDataSeeder.readSeededSeats()`의 `HOT` 분포 `SOLD` 좌석 이중 메모리 적재 개선
  - **출처**: PR `#7` 코드 리뷰 `P3`, [BenchDataSeeder.java](../ticketing-core/src/main/java/com/tiggle/core/bench/BenchDataSeeder.java)
  - **배경과 내용**: `HOT` 분포로 대량 좌석(예: 20만 석 이상)을 시딩할 때 `readSeededSeats()`가 모든 `SOLD` 좌석을 `soldSeats` 리스트에 담고, `insertConfirmedReservations()`가 다시 `reservationSeatRows` 리스트에 복사해 힙 사용량이 두 배로 늘어납니다. `M4` 성능 측정에서 대량 시딩을 수행할 때 배치 단위로 소비하도록 구조를 정리합니다.
  - **완료 조건**: `HOT` 분포 대량 시딩에서 중간 `reservationSeatRows` 전체 적재가 제거되고 `BenchDataSeederIntegrationTest`가 통과합니다.

### M3-2 Outbox와 Kafka

- **BL-003 (`open`)**: 회원 탈퇴(`AUTH-05`) 이벤트 Outbox 및 Kafka 발행 연결
  - **출처**: [handoff-m1-1.md](handoff/handoff-m1-1.md) (M1-1 U7)
  - **배경과 내용**: M1-1에서는 회원 논리 삭제와 토큰 회수만 구현했습니다. M3-2에서 탈퇴 트랜잭션과 함께 Outbox 테이블에 탈퇴 이벤트를 기록하고 Kafka로 발행합니다.
  - **완료 조건**: 회원 탈퇴 시 Outbox 기록과 Kafka 이벤트 발행을 검증하는 통합 테스트가 통과합니다.

- **BL-004 (`open`)**: 행사 등록 및 수정(`ORG-01`) 이벤트 Outbox 및 Kafka 발행 연결
  - **출처**: [m1-2.md](work-units/m1-2.md) (M1-2 U2 사전 등록)
  - **배경과 내용**: M1-2에서는 행사 등록과 수정의 DB 반영만 구현합니다. M3-2에서 행사 변경 이벤트를 Outbox를 거쳐 Kafka로 발행합니다.
  - **완료 조건**: 행사 변경 시 Outbox 기록과 Kafka 이벤트 발행을 검증하는 통합 테스트가 통과합니다.

### 품질 정비 및 정책 확정 시점 (상시 점검)

- **BL-005 (`open`)**: 테스트 코드 정적 분석(`compileTestJava` ErrorProne 및 `checkstyleTest`) 활성화 검토
  - **출처**: [handoff-m1-1.md](handoff/handoff-m1-1.md) (M1-1 코드 리뷰 P3 보류)
  - **배경과 내용**: 기존 `checkstyle.xml`의 `MethodLength`(80줄)와 `CyclomaticComplexity` 기준이 통합 테스트 작성과 마찰할 수 있어 보류했습니다. 테스트 전용 Checkstyle 완화 기준을 별도로 두고 활성화하는 방안을 검토합니다.
  - **완료 조건**: 테스트 전용 정적 분석 규칙을 적용하고 전체 테스트 빌드 통과를 확인합니다.

- **BL-006 (`open`)**: 회원 탈퇴 시 개인정보(`name`, `email`, `provider_id`) 마스킹 및 익명화 정책 반영
  - **출처**: [handoff-m1-1.md](handoff/handoff-m1-1.md) (M1-1 U7)
  - **배경과 내용**: 재가입 제한 기간과 법정 보관 기간이 확정되는 시점에 탈퇴 회원의 개인정보 즉시 마스킹 또는 일정 기간 후 배치 익명화 정책을 반영합니다.
  - **완료 조건**: 익명화 정책을 문서화하고 관련 도메인 로직과 테스트를 반영합니다.

- **BL-007 (`open`)**: 팀 공용 API 명세(`specs/`) 및 공용 정책서 확정 시 개인 결정 정책 동기화
  - **출처**: [README.md](milestones/README.md), [handoff-m1-1.md](handoff/handoff-m1-1.md), [handoff-m1-2.md](handoff/handoff-m1-2.md)
  - **배경과 내용**: 공용 API 명세와 팀 정책서가 확정되면 M1-1(토큰 수명, 탈퇴 조건 등)과 M1-2(행사 수정 제한, 예매 오픈, 이미지 제한, S3 운영 규칙 등)의 개인 결정 사항을 대조해 필요한 차이를 조정합니다.
  - **완료 조건**: 공용 명세와 개인 구현 간 차이를 점검하고 조정 결과 또는 유지 근거를 기록합니다.

- **BL-011 (`done`)**: `RefreshTokenCookieManager` 계층 정리 및 `presentation -> infrastructure` 금지 ArchUnit 규칙 활성화
  - **출처**: PR `#6` 2차 코드 리뷰 `P3`, [DomainBoundaryArchTest.java](../ticketing-core/src/test/java/com/tiggle/core/architecture/DomainBoundaryArchTest.java), [RefreshTokenCookieManager.java](../ticketing-core/src/main/java/com/tiggle/core/auth/infrastructure/RefreshTokenCookieManager.java)
  - **배경과 내용**: `auth.presentation` 패키지의 `AuthController`와 `MemberController`가 `auth.infrastructure.RefreshTokenCookieManager`를 직접 참조하고 있어 `presentation -> infrastructure` 금지 규칙을 바로 추가할 수 없었습니다. `auth.application` 패키지에 `RefreshTokenCookieProvider` 포트 인터페이스를 추가하고 `RefreshTokenCookieManager`가 이를 구현하도록 정리한 뒤 `DomainBoundaryArchTest`에 `presentationLayerDoesNotDependOnInfrastructureLayer` 규칙을 활성화했습니다.
  - **완료 조건**: `auth` 도메인 컨트롤러가 `infrastructure` 패키지를 직접 참조하지 않도록 정리되고, `DomainBoundaryArchTest`의 `presentation -> infrastructure` 금지 규칙과 `auth` 도메인 테스트가 모두 통과합니다. (반영 완료)

- **BL-012 (`open`)**: 다수 필드 `record`와 값 객체의 `@Builder`(`builder()`) 강제 ArchUnit 규칙 검토
  - **출처**: [handoff-m1-2.md](handoff/handoff-m1-2.md) (`BL-011 후속` `RefreshTokenCookieSpec` `@Builder` 도입 논의), [checkstyle.xml](../config/checkstyle/checkstyle.xml), [code-style.md](harness/code-style.md)
  - **배경과 내용**: 현재 Checkstyle의 `ParameterNumber`(`max = 7`)는 단순 개수 제한만 가능하고 조건부 `@Builder` 강제는 지원하지 않습니다. 메서드와 Spring 빈의 의존성 주입 생성자에 대한 상한은 유지하되, 일정 개수(예: 5개) 이상의 필드를 가지거나 같은 타입이 연속되는 `record`와 값 객체에 `builder()` 정적 메서드 존재를 ArchUnit으로 자동 검증할지 기존 DTO와 엔티티 전수 점검과 함께 검토합니다.
  - **완료 조건**: 대상 범위(예외 대상 포함)와 임계 개수를 확정한 뒤 ArchUnit 규칙과 기존 대상 클래스의 `@Builder` 적용 또는 현행 유지 결정을 문서화합니다.
