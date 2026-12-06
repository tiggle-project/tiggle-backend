# M0 기반 준비 핸드오프

## 0. 참조 문서

- [용환 README](../../README.md) — 개인 구현 범위, 모듈 이름, CI 배치 기준.
- [M0 계획](../../../docs/milestones/m0.md) — 개인 작업 범위와 완료 조건.
- [Tiggle 하네스](../../../docs/harness/README.md) — 개인 폴더 경로와 Git 추적 기준.
- [핸드오프 컨벤션](../../../docs/harness/personal_convention/handoff_convention.md) — 작업 단위 설계와 계획 승인 기준.
- [작업 범위 컨벤션](../../../docs/harness/personal_convention/work_scope_convention.md) — 채팅별 작업 범위와 검증 기준.

이번 작성에는 위 공용 규칙의 구조와 작업 단위 기준을 적용했다. 용환 폴더 전용 AGENTS.md는 현재 Git 추적 파일에 없다.

## 1. 이슈와 브랜치

- 작업 이름은 용환 M0 기반 준비.
- 작업 브랜치는 `feat/yonghwan-m0`, 작성 시점 HEAD는 `368bf6e`.
- U1 착수 전 작업 트리에는 이 핸드오프가 미추적 파일로 있었다. U1 파일을 추가했고 커밋 전이다.
- 사용자 요청에 따라 GitHub 이슈 없이 진행하며 파일명은 `m0-handoff.md`를 사용한다.

## 2. 목표, 범위, 선행 조건

용환 폴더에서 앱을 빌드하고, 로컬 PostgreSQL을 연결해 기동하고, CI에서 검증할 수 있게 한다. M0 개인 작업을 범위로 하며, 공용 명세 작성과 M1 기능 구현은 별도 범위다. U1은 JDK 21이 필요하고 U3은 Docker 엔진과 PostgreSQL 메이저 버전 결정이 필요하다.

## 3. 프로젝트 맥락

Tiggle은 같은 티켓 예매 조건에서 동시성 제어 방식을 비교한다. 각 팀원은 자기 폴더에서 백엔드를 구현한다. 용환의 M0 산출물은 이후 실험의 출발점인 단일 Spring Boot 앱과 개발 환경이다.

## 4. 핵심 기술 계약

- 용환 폴더에 Gradle Wrapper와 ticketing-core 구현 골격을 작성했다. 로컬 빌드와 컨텍스트 테스트가 통과했고 실행 JAR가 생성됐다.
- 예정된 빌드 입력은 JDK 21과 저장소의 Gradle Wrapper다. 빌드 산출물은 `ticketing-core` 패키지이며 테스트 실패 시 빌드가 실패해야 한다.
- 로컬 DB 연결 정보는 환경 변수로 입력하고, 저장소에는 값의 형식을 보여 주는 예시만 둔다.
- 로컬 기동의 확인 기준은 헬스 `UP`과 OpenAPI HTTP 200이다.

## 5. 작업 단위와 현재 상태

- **설계 공유** — 아래 순서로 독립 검증 가능한 동작을 제안한다.
- **사용자 확인** — 이슈 없이 진행하기로 했다. 사용자가 Gradle Wrapper와 ticketing-core 골격 구현 및 빌드 검증을 요청해 U1에 착수했다.
- **구현 결정** — M0에 `ticketing-core` 하나를 둔다. 도메인 공개 경계와 PostgreSQL 버전은 해당 단위에서 확정한다.
- **구현 결과** — U1 완료. Gradle Wrapper 8.14.3과 Spring Boot 3.5.16을 사용했다. 커밋 전이며 U2~U6은 미착수다.

| 단위와 상태 | 목표 동작 및 분리 근거 | 대상과 테스트 | 검증 및 결정 의존 |
| --- | --- | --- | --- |
| U1 Gradle 골격 · done | Wrapper로 앱 모듈을 빌드한다. DB 없이 검증할 수 있는 첫 단위다. | Gradle Wrapper·설정·버전 카탈로그, 앱 진입점. 테스트는 Spring 컨텍스트 기동. | `.\gradlew.bat build`. JDK 21 사용. 프로젝트 목록과 빌드 통과. 6절 참고. |
| U2 도메인 경계 · pending | 여섯 도메인 간 금지 의존을 테스트가 검출한다. 로컬 인프라와 별개다. | 도메인 패키지 골격. 테스트는 ArchUnit과 의도적인 위반 사례 확인. | `.\gradlew.bat :ticketing-core:test --tests "*DomainBoundaryArchTest"`. 공개 패키지 방식 제안. 경계 테스트 미작성. |
| U3 로컬 인프라 · pending | Compose PostgreSQL에 앱이 연결되고 Flyway가 초기 스키마를 적용한다. DB 버전 결정과 실행 환경이 별도다. | Compose 프로필·환경 변수 예시·DB 설정·마이그레이션. 테스트는 PostgreSQL 연결과 마이그레이션 검증. | `docker compose --profile postgres up -d --wait`, `.\gradlew.bat build`. PostgreSQL 버전 합의 대기. Redis·Kafka는 프로필 기동을 별도로 확인한다. |
| U4 헬스와 OpenAPI · pending | 앱이 헬스와 OpenAPI 확인 경로를 제공한다. HTTP 확인 항목을 따로 검증할 수 있다. | Actuator·springdoc 설정. 테스트는 헬스 `UP`, `/v3/api-docs` HTTP 200, Swagger UI 접속. | 앱 기동 후 HTTP 응답 확인과 `.\gradlew.bat build`. U3 연결 설정 선행. 확인 경로 미노출. |
| U5 CI · pending | 용환 폴더 변경 PR에서 빌드가 실행된다. GitHub 실행 경로가 로컬과 다르다. | 루트 `.github/workflows/yonghwan.yml`. 테스트는 경로 필터 동작과 CI 빌드 결과 확인. | 로컬 `.\gradlew.bat build --no-daemon --stacktrace`, 이후 PR 체크 결과 확인. 워크플로 미작성. |
| U6 기술 스파이크 · pending | 선택한 M0 기술을 작은 예제로 시연한다. 학습 목표와 앱 실행 검증이 별도다. | 대상 기술과 예제 범위는 착수 시 결정. 테스트는 선택한 기술의 목표 동작 재현. | 예제 실행과 시연 결과 기록. 기술 선택 대기. |

## 6. 검증 상태

- 2026-12-06 사용자 로컬 PowerShell에서 `.\gradlew.bat projects`와 `.\gradlew.bat build`를 확인했다.
- 로컬 산출물에서 `TicketingCoreApplicationTest` 1건 통과와 `ticketing-core/build/libs/ticketing-core-0.0.1-SNAPSHOT.jar` 생성 여부를 확인했다.

## 7. 남은 위험과 다음 작업

- 다음 단위는 U2 도메인 경계다. 공개 api 패키지 방식은 5절에 제안으로 기록되어 있다.
- Linux CI를 추가할 때 Git에 기록된 gradlew 실행 권한(100755)을 확인한다.
- PostgreSQL 공통 버전은 U3 착수 전 확인한다.

## 8. 바로 다음 채팅 작업 (pending)

U2의 도메인 경계 계획을 검토한다. ticketing-core 안에 여섯 도메인 패키지와 ArchUnit 규칙을 두고, 다른 도메인의 내부 참조를 검사하는 테스트를 실행한다. 검증 명령은 5절 U2를 따른다.
