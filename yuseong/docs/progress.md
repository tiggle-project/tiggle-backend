# 유성 Tiggle 진행 현황

> 최종 갱신: 2026-12-30. 공용 `docs/progress.md`의 다중 팀원 머지 충돌을 피하기 위해 `yuseong/` 폴더 안에서 개인 마일스톤 진행 상태를 관리하는 현황판입니다. 단계의 범위와 완료 조건은 [milestones/](milestones/README.md)를 기준으로 하며, 마일스톤 간 이월 과제는 [backlog.md](backlog.md)에서 별도로 추적합니다.

## 상태 범례

- `⬜` 미착수
- `🟦` 진행 중
- `✅` 완료

## 단계별 현황

- ✅ **M0 기반 준비**: [m0.md](work-units/m0.md) (PR `#1` 머지 완료)
- ✅ **M1-1 회원, 인증 및 권한**: [m1-1.md](work-units/m1-1.md) (U1부터 U12까지 구현, CodeRabbit 리뷰 반영 및 PR `#3` 머지 완료)
- ✅ **M1-2 주최자 백오피스**: [m1-2.md](work-units/m1-2.md) (U1부터 U17까지 구현, 코드 리뷰 반영 및 PR `#6` 머지 완료)
- ✅ **M1-3 좌석 조회와 예약**: [m1-3.md](work-units/m1-3.md) (U1부터 U12까지 구현, PR `#7` 코드 리뷰 반영 및 머지 완료)
- 🟦 **M2 동시성 1차**: [m2.md](work-units/m2.md) (U1 완료, U2 착수 대기)
- ⬜ **M3-1 Redis Lua 선점과 TTL 만료**
- ⬜ **M3-2 Outbox와 Kafka**
- ⬜ **M3-3 결제(mock PG)**
- ⬜ **M4 성능 측정**
- ⬜ **M5 대기열과 실시간 화면**
- ⬜ **M6 운영 품질**
- ⬜ **M7 알림 서비스 분리**
- ⬜ **M8 검색, 집계 및 랭킹**
- ⬜ **M9 선착순 쿠폰**
- ⬜ **M10 정산 배치**
- ⬜ **M11 부정 예매 방지와 감사 로그**
- ⬜ **M12 클라우드 인프라**
- ⬜ **M13 패키징**

## 최근 변경

- 2026-12-29: `M1-3` PR `#7`(`U11`, `U12` 코드 리뷰 후속 포함)의 `main` 머지(`2cb4101`)를 반영하고, `feat/yuseong-m2` 브랜치에서 확정된 설계 결정에 따라 `M2` 작업 단위([m2.md](work-units/m2.md)), 테스트 시나리오([m2.md](test-scenarios/m2.md)), 핸드오프([handoff-m2-1.md](handoff/handoff-m2-1.md))를 수립했습니다.
- 2026-12-29: `M1-3` 코드 리뷰 후속(`U9` `23cc9a3`, `U10` `a154c08`), 테스트 명명 통일(`049cffd`), 결과 `record`와 `presentation` 계층의 `@Entity` 의존 차단 리팩터링(`fca936f`, `64b38e6`, `7d55b2f`, `bd9f227`), 하네스 문서 반영(`d099f28`) 및 PR 생성 전 전체 검증(`./gradlew check --no-daemon`, 68개 클래스의 525개 테스트 통과)을 마치고 PR 생성을 위해 현황판을 최신화했습니다.
- 2026-12-28: M1-3 마지막 단위인 U8(`BENCH-01` `bench-seed` 프로파일 배치 시더와 `scripts/seed-bench-data.sh` 래퍼, `Taskfile.yml`의 `bench:seed` 태스크, `5cb068e`) 구현과 마감 전체 테스트 검증(`./gradlew check --no-daemon`, 65개 클래스의 516개 테스트 통과)을 마쳐 M1-3을 완료 상태로 전환했습니다.
- 2026-12-28: M1-3 U7(`AUTH-05`, `BL-001` `MemberWithdrawalGuard` 포트 도입 및 진행 중 예약 탈퇴 차단) 구현과 검증을 완료하고 `BL-001`과 `BL-009`(`U1`, `U2`, `U4` 반영 완료)를 `done`으로 갱신했습니다. 앞서 U1(`eba2017`), U2(`43283da`), U3(`7ec0826`, `b024209`), U4(`3f9da42`, `dbba78a`), U5(`ead8f4d`), U6(`b24c411`) 및 쓰기 전용 서비스 트랜잭션 규칙 정비(`52f4d50`)까지 완료했습니다.
- 2026-12-24: M1-2 PR `#6`(U8부터 U17까지 코드 리뷰 반영 및 `BL-011` 계층 경계 마무리 포함)의 `main` 머지(`aeed186`)를 반영하고, `feat/yuseong-m1-3` 브랜치에서 이월 과제(`BL-001`, `BL-009`) 편입과 함께 M1-3 작업 단위([m1-3.md](work-units/m1-3.md)), 테스트 시나리오([m1-3.md](test-scenarios/m1-3.md)), 핸드오프([handoff-m1-3.md](handoff/handoff-m1-3.md))를 수립했습니다.
- 2026-12-21: M1-2 U6(`ORG-05` 행사 이미지 S3 Presigned URL 업로드 및 LocalStack 종단 간 검증, `84781ab`, `b45f90f`)에 이어 마지막 작업 단위인 U7(`ORG-06` 예매 오픈 및 마감 자동 전환 스케줄러와 PostgreSQL JDBC ShedLock, `V6__create_shedlock.sql`) 구현을 완료했습니다.
- 2026-12-18: M1-2 U4(`ORG-02`, `EVT-02`, `14b9849`)와 U5(`EVT-01` QueryDSL 동적 검색, `V5` 복합 인덱스 및 `EXPLAIN ANALYZE` 분석, `c5206a5`) 구현 및 푸시를 완료했습니다.
- 2026-12-16: M1-2 U2(`94e105a`) 및 ADR-003 문서(`7bcc197`) 커밋 및 푸시에 이어, U3(회차 등록 및 좌석 배치, 등급, 가격 일괄 등록 API: `ORG-03`, `ORG-04`) 구현과 단위 및 통합 테스트(10개 스위트 75개 테스트) 검증을 완료했습니다.
- 2026-12-15: M1-2 U1 Step 1(`c2c3677`), 규칙 보완(`edcf911`), U1 Step 2(`e10e158`) 커밋 및 푸시에 이어, U2(주최자 행사 등록과 수정 API: `ORG-01`, `AUTH-07`) 구현과 단위 및 통합 테스트(8개 스위트 56개 테스트) 검증을 완료했습니다.
- 2026-12-11: M1-1 PR `#3` 머지를 반영하고, 마일스톤 간 이월 과제 관리 체계([backlog.md](backlog.md))와 개인 마일스톤 사본([milestones/](milestones/README.md))을 정비한 뒤 M1-2 작업 단위([m1-2.md](work-units/m1-2.md))와 테스트 시나리오([m1-2.md](test-scenarios/m1-2.md)) 초안을 수립했습니다.
- 2026-12-10: M1-1 PR 전 코드 리뷰 반영 단위(U8부터 U11까지) 구현과 마감 전체 빌드 검증(21개 테스트 클래스, 158개 테스트 통과)을 완료했습니다.
- 2026-12-09: M1-1 PR 생성 전 코드 리뷰 9건(OAuth2 Login CSRF 방어, `JwtAuthenticationFilter.shouldNotFilter`, Redis ZSET 세션 인덱스, OAuth2 302 Redirect 전환 등)을 반영하기 위해 U8부터 U11까지 작업 단위를 추가했습니다.
- 2026-12-08: M1-1(U1부터 U7까지) 회원, 인증 및 권한 구현과 전체 빌드 검증(20개 테스트 클래스, 134개 테스트 통과)을 완료했습니다.
- 2026-12-03: M0 완료(PR `#1` 머지) 및 M1-1 작업 단위와 테스트 시나리오 계획 수립을 반영했습니다.
