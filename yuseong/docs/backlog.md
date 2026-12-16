# 마일스톤 간 이월 과제 백로그

> 최종 갱신: 2026-12-16. 이전 마일스톤에서 의도적으로 후속 단계에 넘긴 기능 연결, 성능 측정, 품질 정비 및 정책 동기화 과제를 추적하는 단일 문서입니다. 새 마일스톤이나 이슈의 작업 단위 계획을 수립할 때 [work-unit-guide.md](harness/work-unit-guide.md) 절차에 따라 현재 단계에 해당하는 이월 과제를 먼저 확인하고 작업 단위에 반영합니다.

## 상태 범례

- `open`: 아직 대상 마일스톤이나 조건에 도달하지 않아 대기 중인 과제입니다.
- `in_progress`: 현재 진행 중인 마일스톤의 작업 단위에 편입된 과제입니다.
- `done`: 구현과 검증을 마치고 반영을 완료한 과제입니다.

## 대상 마일스톤별 이월 과제

### M1-3 좌석 조회와 예약

- **BL-001 (`open`)**: `AUTH-05` 회원 탈퇴 시 진행 중 예약 검사 연결
  - **출처**: [handoff-m1-1.md](handoff/handoff-m1-1.md) (M1-1 U7)
  - **배경과 내용**: M1-1 시점에는 예약 도메인이 아직 없어 회원 탈퇴 시 진행 중 예약 존재 여부 검사를 연결하지 못했습니다. M1-3 작업 5에서 `reservation` 공개 API를 통해 진행 중 예약이 있는 회원의 탈퇴를 거절하도록 연결합니다.
  - **완료 조건**: 진행 중 예약이 있을 때 탈퇴 거절(`409`)과 없을 때 정상 탈퇴를 확인하는 통합 테스트가 통과합니다.

### M2 동시성 1차 및 M4 성능 측정

- **BL-002 (`open`)**: `JwtAuthenticationFilter` 매 요청 DB 조회 병목 측정 및 Redis 캐시 전환 검토
  - **출처**: [handoff-m1-1.md](handoff/handoff-m1-1.md) (M1-1 U4, U12), [ADR-001-token-storage-and-blacklist.md](adr/ADR-001-token-storage-and-blacklist.md) 4절
  - **배경과 내용**: 권한 변경과 탈퇴 즉시 반영을 위해 인증 필터가 매 요청마다 `MemberRepository.findById` PK 단건 조회를 수행합니다. 부하 테스트 단계에서 병목 여부를 실측하고, 기준을 초과하면 `ADR-001` 4절의 `auth:member-state:{memberId}` Cache-Aside 및 `MGET` 1회 통합 조회 설계로 전환합니다.
  - **완료 조건**: 부하 테스트 실측 수치를 기록하고, 유지 또는 Redis 캐시 전환 결과를 ADR에 갱신합니다.

- **BL-008 (`open`)**: `OrganizerScheduleService.replaceSeatLayout` 대량 좌석 등록 성능 측정 및 Bulk Insert 전환 검토
  - **출처**: [OrganizerScheduleService.java](../ticketing-core/src/main/java/com/tiggle/core/organizer/application/OrganizerScheduleService.java), [Seat.java](../ticketing-core/src/main/java/com/tiggle/core/organizer/domain/Seat.java)
  - **배경과 내용**: `Seat` 엔티티가 `GenerationType.IDENTITY` 전략을 사용하므로 Hibernate의 JDBC Batch Insert가 비활성화되어, `seatRepository.saveAll` 호출 시 좌석 수만큼 단건 `INSERT` 쿼리가 실행됩니다. 좌석 등급(`SeatGrade`)은 건수가 적어 JPA `saveAll`을 유지하되, 대규모 공연장(1,000석, 5,000석, 10,000석 이상) 기준으로 `seatRepository.saveAll`의 응답 시간과 쿼리 수를 실측하고, 병목이 확인되면 `JdbcTemplate.batchUpdate`와 `rewriteBatchedStatements=true` 기반 Bulk Insert로 전환을 검토합니다.
  - **완료 조건**: 규모별(1,000석, 5,000석, 10,000석 등) 좌석 일괄 등록 성능 실측 결과를 기록하고, 유지 또는 Bulk Insert 전환 전후 비교 수치를 문서화합니다.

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
