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
- 작업 브랜치는 `feat/yonghwan-m0`, 현재 HEAD는 `5742df2`.
- U5 착수 전 작업 트리는 깨끗했다. U5 변경은 커밋 전이다.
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
- **구현 결정** — M0에 `ticketing-core` 하나를 둔다. 다른 도메인 의존은 공개 api 패키지로 제한하고 도메인 간 순환을 금지한다. 공용 현황판에 PostgreSQL 버전 합의가 기록되지 않아 용환 구현은 유성 M0와 동일하게 PostgreSQL 17을 사용한다. Compose와 Testcontainers의 이미지를 맞췄다.
- **구현 결과** — U1 완료. Gradle Wrapper 8.14.3과 Spring Boot 3.5.16을 사용했다. U1 커밋은 e7bdec8이다. U2 완료. 공개 api 경계와 순환 금지 규칙을 추가했고 로컬 테스트와 전체 빌드가 통과했다. U2 커밋은 1dc7e04이다. U3 설정과 테스트를 작성했으며 PostgreSQL 기동과 Flyway V1 적용을 확인했다. 재시작 후 V1 중복 적용이 없음을 확인했다. 로컬 전체 빌드가 통과해 U3를 완료했다. U3 커밋은 e3cafe1이다. U4 완료. 로컬 전체 빌드와 실행 앱의 세 엔드포인트를 확인했다. U4 커밋은 753e2db이다. U5 완료. 워크플로 작성 후 main 대상 PR에서 `yonghwan CI`가 실행되고 빌드·테스트가 성공했다. U5 관련 최종 커밋은 5742df2이다. U6은 미착수다.

| 단위와 상태 | 목표 동작 및 분리 근거 | 대상과 테스트 | 검증 및 결정 의존 |
| --- | --- | --- | --- |
| U1 Gradle 골격 · done | Wrapper로 앱 모듈을 빌드한다. DB 없이 검증할 수 있는 첫 단위다. | Gradle Wrapper·설정·버전 카탈로그, 앱 진입점. 테스트는 Spring 컨텍스트 기동. | `.\gradlew.bat build`. JDK 21 사용. 프로젝트 목록과 빌드 통과. 6절 참고. |
| U2 도메인 경계 · done | 여섯 도메인 간 금지 의존을 테스트가 검출한다. 로컬 인프라와 별개다. | 도메인 패키지 골격. 테스트는 ArchUnit과 의도적인 위반 사례 확인. | `.\gradlew.bat :ticketing-core:test --tests "*DomainBoundaryArchTest"`. 공개 api 방식 적용. 위반 검출 확인. 로컬 ArchUnit 테스트와 전체 빌드 통과. |
| U3 로컬 인프라 · done | Compose PostgreSQL에 앱이 연결되고 Flyway가 초기 스키마를 적용한다. DB 버전 결정과 실행 환경이 별도다. | Compose 프로필·환경 변수 예시·DB 설정·마이그레이션. 테스트는 PostgreSQL 연결과 마이그레이션 검증. | `docker compose --profile postgres up -d --wait`, `.\gradlew.bat build`. PostgreSQL 17 적용. 프로필 구성 검증 통과, PostgreSQL 기동과 V1 적용 확인. 재시작 후 V1 1건 확인. 로컬 전체 빌드 통과. |
| U4 헬스와 OpenAPI · done | 앱이 헬스와 OpenAPI 확인 경로를 제공한다. HTTP 확인 항목을 따로 검증할 수 있다. | Actuator·springdoc 설정. 테스트는 헬스 `UP`, `/v3/api-docs` HTTP 200, Swagger UI 접속. | 앱 기동 후 HTTP 응답 확인과 `.\gradlew.bat build`. U3 연결 설정 선행. Actuator는 health만 HTTP 노출. springdoc 2.8.8은 유성 M0와 동일. 기존 PostgreSQL 통합 테스트에 MockMvc 응답 검증 추가. |
| U5 CI · done | 용환 폴더 변경 PR에서 빌드가 실행된다. GitHub 실행 경로가 로컬과 다르다. | 루트 `.github/workflows/yonghwan.yml`. 테스트는 경로 필터 동작과 CI 빌드 결과 확인. | 로컬 `bash ./gradlew build --no-daemon --stacktrace`와 main 대상 PR의 `yonghwan CI` 성공 확인. Java 21과 Ubuntu 러너 설정. |
| U6 기술 스파이크 · pending | 선택한 M0 기술을 작은 예제로 시연한다. 학습 목표와 앱 실행 검증이 별도다. | 대상 기술과 예제 범위는 착수 시 결정. 테스트는 선택한 기술의 목표 동작 재현. | 예제 실행과 시연 결과 기록. 기술 선택 대기. |

## 6. 검증 상태

- 2026-12-06 사용자 로컬 PowerShell에서 `.\gradlew.bat projects`와 `.\gradlew.bat build`를 확인했다.
- 로컬 산출물에서 `TicketingCoreApplicationTest` 1건 통과와 `ticketing-core/build/libs/ticketing-core-0.0.1-SNAPSHOT.jar` 생성 여부를 확인했다.

- U2 별도 검증은 JDK 21, Eclipse Java Compiler, JUnit Platform Console과 ArchUnit 1.5.1로 실행했다. 실제 DomainBoundaryArchTest의 규칙 두 건은 정상 클래스와 단방향 공개 API 참조에서 모두 통과했다. 임시 내부 참조에서는 공개 경계 규칙만 실패했고, 공개 API를 통한 auth → reservation → auth 순환에서는 순환 규칙만 실패했다. 검증용 클래스는 임시 디렉터리에서 사용했다.
- 2026-12-07 사용자 로컬 PowerShell에서 `.\gradlew.bat :ticketing-core:test --tests "*DomainBoundaryArchTest"`와 `.\gradlew.bat build` 통과를 확인했다. 로컬 Gradle 테스트 결과에는 ArchUnit 2건과 Spring Boot 컨텍스트 1건이 모두 통과했다.

- U3 Compose 정적 검증 통과. `docker compose --env-file .env.example --profile <프로필> config --services`에서 postgres, redis, kafka는 각 서비스만, all은 세 서비스를 표시했다. `docker compose --env-file .env.example --profile all config --quiet`도 통과했다.
- 사용자 로컬에서 PostgreSQL Compose 컨테이너가 Healthy 상태에 도달했고 Spring Boot bootRun으로 기동했다. 사용자 psql 조회와 별도 JDBC 조회에서 flyway_schema_history의 V1 initial schema 성공 행 1건을 확인했다. 사용자가 `.\gradlew.bat :ticketing-core:bootRun`으로 앱을 재시작한 뒤에도 V1 이력이 한 건임을 확인했다.
- 2026-12-11 사용자 로컬에서 `gradlew build` 통과를 확인했다. Gradle 테스트 보고서에서 ArchUnit 2건과 PostgreSQL·Flyway 통합 테스트 1건 모두 실패·오류·건너뜀 없이 통과했다.

- 2026-12-12 사용자 로컬에서 Gradle 전체 빌드 통과를 확인했다. 테스트 보고서에서 ArchUnit 2건, Flyway 1건, 헬스·OpenAPI·Swagger 3건이 모두 통과했다. 사용자가 실행 앱에서 /actuator/health, /v3/api-docs, /swagger-ui/index.html 응답을 모두 확인했다.

- U5 워크플로 YAML 파싱과 main 대상 PR 경로 필터를 확인했다. 2026-12-14 사용자가 main 대상 PR의 `yonghwan CI` 성공을 확인했다.

## 7. 남은 위험과 다음 작업

- 다음 단위는 U6 기술 스파이크다.
- PostgreSQL 공통 버전 합의가 문서화되면 Compose와 Testcontainers에 동일하게 반영한다.
- Git에 기록된 gradlew 모드는 100644다. CI는 bash로 Wrapper를 실행한다.

## 8. 바로 다음 채팅 작업 (pending)

U6 기술 스파이크의 대상 기술과 학습 목표를 결정한 뒤, 반나절 분량의 독립 예제를 구현하고 실행 결과를 기록한다.
