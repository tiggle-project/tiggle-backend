# M0 기반 준비 핸드오프 (은현)

> GitHub Issue가 아직 없어 `issue-{번호}-handoff.md` 대신 이 이름을 씁니다. 이슈가 생기면 `issue-{번호}-handoff.md`로 이름을 바꾸고 링크를 고칩니다.

## 0. 참조 문서

- [docs/harness/README.md](../../../docs/harness/README.md): Tiggle 적용 사항(경로, 핸드오프 추적). 읽고 적용.
- [handoff_convention.md](../../../docs/harness/personal_convention/handoff_convention.md): 이 문서의 구조, 작업 단위 설계, 계획 승인 절차, 크기 관리. 읽고 적용.
- [work_scope_convention.md](../../../docs/harness/personal_convention/work_scope_convention.md): 한 채팅 한 단위, `git diff --check`, 보고 형식. 읽고 적용.
- [docs/milestones/m0.md](../../../docs/milestones/m0.md): 개인 작업 1~6의 목표와 확인 방법. 읽음.
- [eunhyeon/README.md](../../README.md): 권장 모듈 구성과 도메인 구분(`auth`, `organizer`, `reservation`, `payment`, `coupon`, `audit`). 단위 4의 도메인 목록 기준.
- [AGENTS.md](../../AGENTS.md): 이 폴더의 세션 시작 절차, 검증 범위, 기록 규칙. M0 구현 뒤에 추가(2026-12-19).
- 없는 참조: `testing_convention.md`, `comment-style.md`(harness README "아직 없는 참조 대상"대로 건너뜀).
- 참고만 한 구성: `siyeong/`, `yuseong/`(머지됨). 복사하지 않음.

## 1. 이슈와 브랜치

- Issue: 없음(2026-12-17 `gh issue list` 결과 0건, 실제 확인)
- 브랜치: `feat/eunhyeon-m0`, 작업 위치 `C:\tiggle`
- 시작 HEAD: `69bebee`. 2026-12-29에 `origin/main`(`aeed186`) 위로 rebase해서 아래 해시는 rebase 뒤의 값입니다. `docs/progress.md` 충돌은 두 칸을 모두 살려 해결했습니다.
- 기록 시점 HEAD: `26249b4`(AGENTS.md 추가). 이 문서를 고친 커밋은 이 값보다 하나 뒤입니다. 2026-12-29 push, PR #8
- 단위별 커밋: 단위 1 `2c2e64f`, 단위 2 `b4f95f7`, 단위 3 `b160187`, 단위 4 `962161b`, 핸드오프 정리 `4b183e4`, 단위 5 `07854cf`, 핸드오프 최신화 `ee157b9`, 단위 6 `e662ff4`, 단위 7 `1c45f93`, 단위 8 `2eed2d5`, 단위 9 `efa4ebb`, 단위 10 `8c8a7d9`, progress.md 갱신 `b203001`, AGENTS.md `26249b4`

## 2. 목표와 범위

- 범위: M0 개인 작업 1(Gradle 멀티모듈 골격), 개인 작업 2(도메인 패키지와 경계 규칙), 개인 작업 3(springdoc-openapi 연결), 개인 작업 4(Docker Compose 구성), 개인 작업 5(GitHub Actions), 그리고 개인 작업 2보다 앞에 둔 린트 도구 연결(m0.md에 없는 항목, 사용자 요청)
- 이후 범위: 개인 작업 6(스파이크)은 단위를 추가해 이어서 진행합니다.
- 제외: 루트 공용 영역과 다른 팀원 폴더 수정(예외: m0.md가 위치를 정한 `.github/workflows/eunhyeon.yml` 하나), `docs/progress.md` 갱신(공용 파일이라 PR 단계에서 따로 확인)

## 3. 프로젝트 맥락

Tiggle은 이후 `mock-pg`(M3), `notification-service`(M7), `settlement-batch`(M10) 같은 모듈이 늘어납니다. 지금은 `ticketing-core` 하나만 두되, 모듈을 추가할 틀(`settings.gradle.kts`의 `include`), 모듈 공통 설정을 한 곳에 두는 틀(루트 `build.gradle.kts`), 버전을 한 곳에서 관리하는 틀(`gradle/libs.versions.toml`)을 먼저 만듭니다. `ticketing-core`는 도메인을 패키지로 나눈 모듈형 모놀리스이고, 도메인 경계는 ArchUnit 테스트로 지킵니다.

## 4. 핵심 기술 계약 (스펙)

- 입력: `eunhyeon/` 폴더에서 `./gradlew build` 실행
- 출력: 종료 코드 0. `ticketing-core` 컴파일, 린트(Spotless, Checkstyle, Error Prone), 테스트(컨텍스트 로딩 1개, 경계 규칙 3개, OpenAPI 문서 2개, 헬스 체크 3개), bootJar 생성. 인프라 없이 통과합니다.
- 인프라 계약: `docker compose --profile <db|redis|kafka|all> up -d`로 띄웁니다. `.env.example`을 `.env`로 복사해 두면 profile 없이 `docker compose up -d`로 셋 모두 뜹니다(M0 완료 조건, 단위 10). 포트는 `127.0.0.1`의 5432, 6379, 9092이고 `POSTGRES_PORT`, `REDIS_PORT`, `KAFKA_PORT` 환경 변수로 바꿉니다. 앱 설정(단위 8)도 같은 변수를 읽습니다.
- 헬스 계약: Compose와 같은 이름의 Spring profile(`db`, `redis`, `kafka`, 그룹 `all`)로 앱을 띄우면 `/actuator/health`에 그 인프라만 구성 요소로 나옵니다. 하나라도 DOWN이면 전체 DOWN(503). 응답에는 이름과 상태만 있고 상세 정보는 없습니다.
- 실행 계약: `./gradlew :ticketing-core:bootRun`으로 띄우면 8080 포트에서 `/v3/api-docs`(OpenAPI JSON)와 `/swagger-ui/index.html`(Swagger UI)이 열립니다.
- 실패 계약: 포맷 위반, Checkstyle 규칙 위반(`main`), 도메인 경계 위반이 있으면 빌드가 실패합니다. Error Prone 경고는 빌드를 막지 않습니다(결정 B).
- 버전 계약(모두 `gradle/libs.versions.toml`에만 적음, 2026-12-17 Maven Central·Gradle 플러그인 포털 기준 최신 확인)
  - Gradle 래퍼 `8.14.4`, Java 툴체인 21
  - Spring Boot `3.5.16`, `io.spring.dependency-management` `1.1.7`
  - Spotless `8.12.0`, Palantir Java Format `2.103.0`, Checkstyle `14.5.0`, Error Prone 플러그인 `5.2.0`, Error Prone `2.54.0`
  - ArchUnit `1.5.1`
  - springdoc-openapi `2.8.17`
  - 인프라 이미지(`compose.yaml`에 적음): `postgres:17-alpine`(팀 결정 전 임시), `redis:7.4-alpine`, `apache/kafka:3.9.2`
- 패키지: `com.tiggle.core`, 도메인은 `com.tiggle.core.{auth, organizer, reservation, payment, coupon, audit}`
- 경계 규칙: "도메인 밖의 클래스는 그 도메인의 `api` 패키지만 참조하고, `api` 패키지는 자기 도메인 내부를 드러내지 않으며, 도메인 사이에 순환 참조가 없다." `main` 코드에만 적용합니다.
- 비밀값: 없음

### 파일 구성(현재)

```
eunhyeon/
  .gitattributes                      # *.bat CRLF, gradlew LF
  gradlew, gradlew.bat, gradle/wrapper/*
  gradle/libs.versions.toml           # 모든 버전
  settings.gradle.kts                 # 이름, 저장소(FAIL_ON_PROJECT_REPOS), include("ticketing-core")
  build.gradle.kts                    # subprojects 공통: 툴체인, 인코딩, JUnit, 린트
  config/checkstyle/checkstyle.xml    # 포맷과 겹치지 않는 규칙 10개
  compose.yaml                        # 로컬 인프라(PostgreSQL, Redis, Kafka), profile로 골라 띄움
  .env.example                        # .env로 복사하면 profile 없이 셋 모두(COMPOSE_PROFILES=all)
  ticketing-core/build.gradle.kts     # Spring Boot 플러그인과 의존성만
  ticketing-core/src/main/java/com/tiggle/core/
    TicketingCoreApplication.java
    config/KafkaHealthIndicator.java  # Spring Boot에 없는 Kafka 헬스 체크
    {auth,organizer,reservation,payment,coupon,audit}/api/*Api.java   # 빈 공개 인터페이스
  ticketing-core/src/main/resources/application.yml   # 접속 정보 기본값, profile별 헬스 체크
  ticketing-core/src/test/java/com/tiggle/core/
    TicketingCoreApplicationTests.java
    OpenApiDocsTest.java
    HealthEndpointTest.java
    architecture/DomainBoundaryArchTest.java
  docs/adr/ADR-001-domain-boundary.md # 도메인 경계 규칙 결정 기록
  docs/handoff/m0-handoff.md          # 이 문서
```

### 설계 결정과 이유

- 저장소(`mavenCentral()`)는 `settings.gradle.kts`에 한 번만 선언하고 `FAIL_ON_PROJECT_REPOS`로 모듈별 선언을 막습니다.
- 모듈 공통 설정은 루트 `subprojects {}`에 둡니다. `build-logic` convention plugin은 미리 컴파일한 플러그인 안에서 버전 카탈로그를 바로 쓸 수 없어 우회 코드가 필요하므로, 모듈이 3개 이상이 되면 다시 검토합니다.
- 루트 `plugins {}`의 플러그인은 `apply false`로 선언해 모듈이 늘어도 클래스로더를 하나로 유지합니다.
- 린트 도구는 맡는 영역을 겹치지 않게 나눕니다. Spotless는 포맷 전부(`main`, `test`), Checkstyle은 포맷터가 못 잡는 코드 모양(`main`만, 테스트 메서드 이름의 밑줄 허용), Error Prone은 버그 패턴(`main`, `test`)입니다.
- 의존성은 지금 쓰는 것만 둡니다(`spring-boot-starter-web`, springdoc, actuator, JDBC와 PostgreSQL 드라이버, Redis, spring-kafka, 테스트 스택, ArchUnit). JPA와 Flyway는 M1에서 넣습니다.
- `eunhyeon/.gitattributes`로 `gradlew.bat`을 CRLF로 둡니다. 루트 `.gitattributes`가 `* text=auto eol=lf`라 배치 파일도 LF가 되는데, 배치 파일은 LF일 때 `goto` 라벨을 못 찾는 경우가 있습니다.
- `gradlew`는 git 인덱스에 100755로 넣습니다. 644면 CI(리눅스)에서 `Permission denied`가 납니다.
- `.gitignore`는 만들지 않습니다. 루트 `.gitignore`가 `.gradle/`, `build/`를 무시하고 `gradle-wrapper.jar`를 예외로 둡니다.

## 5. 작업 단위와 현재 상태

- 계획 승인 상태: 단위 1 승인(2026-12-17). 단위 2·3 승인(2026-12-17, Error Prone은 선택지 B). 단위 4·5 승인(2026-12-17, 공개 창구와 순환 금지). 단위 6 승인(2026-12-17). 단위 7·8 승인(2026-12-17, 앱은 Compose 밖에서 `bootRun`). 단위 9 승인(2026-12-18). 단위 10 승인(2026-12-18)
- 갱신 이력
  - 2026-12-17: 단위 2(공통 빌드 설정을 루트로), 단위 3(린트 도구)을 추가했습니다. 도메인 코드가 생기기 전에 린트를 붙이기 위해 개인 작업 2보다 앞에 둡니다.
  - 2026-12-17: 단위 4(도메인 패키지와 경계 규칙), 단위 5(경계 규칙 ADR)를 추가했습니다.
  - 2026-12-17: 리뷰 지적을 받아 1·2·4절을 현재 상태로 고치고, 완료 단위를 압축했습니다(문서만 변경).
  - 2026-12-17: 단위 6(springdoc-openapi 연결)을 추가했습니다(m0.md 개인 작업 3).
  - 2026-12-17: 단위 7(Docker Compose 인프라), 단위 8(앱의 인프라 연결과 헬스 체크)을 추가했습니다(m0.md 개인 작업 4).
  - 2026-12-17: 단위 9(GitHub Actions 워크플로)를 추가했습니다(m0.md 개인 작업 5).
  - 2026-12-18: 단위 10(M0 완료 조건에 맞춘 Compose 기본 profile)을 추가했습니다. 단위 7은 profile 없이 `docker compose up`하면 아무것도 뜨지 않아 m0.md 완료 조건과 맞지 않았습니다.
- 사용자 확인
  - 구현 전에 스펙(이 문서 4~5절)을 먼저 쓰고 승인받습니다.
  - 단위 하나를 구현하면 커밋 전에 diff를 보여 주고, 리뷰 후 허락받아 커밋합니다.
  - push와 PR은 내용을 먼저 보여 준 뒤에 합니다.

### 단위 1. Gradle 멀티모듈 골격 — done `2c2e64f`

- 변경: `.gitattributes`, 래퍼(`gradlew`, `gradlew.bat`, `gradle/wrapper/*`), `gradle/libs.versions.toml`, `settings.gradle.kts`, `ticketing-core/build.gradle.kts`, `TicketingCoreApplication.java`, `TicketingCoreApplicationTests.java`
- 핵심 결정: 래퍼는 로컬 캐시의 Gradle 8.14.4로 생성. 저장소를 `settings.gradle.kts`에서 `FAIL_ON_PROJECT_REPOS`로 강제. 테스트는 `@SpringBootTest` 컨텍스트 로딩 1개
- 한계: 웹 서버, DB 없음

### 단위 2. 공통 빌드 설정을 루트로 옮기기 — done `b4f95f7`

- 변경: `build.gradle.kts`(새로 만듦), `ticketing-core/build.gradle.kts`
- 핵심 결정: `apply false` + `subprojects {}`. `subprojects` 안에서는 `java {}` 단축 문법을 쓸 수 없어 `extensions.configure<JavaPluginExtension>`을 사용
- 근거: 동작을 바꾸지 않는 리팩터링. 전후 `runtimeClasspath`·`testRuntimeClasspath` 의존성 출력이 같음을 `diff`로 확인

### 단위 3. 린트 도구(Spotless, Checkstyle, Error Prone) — done `b160187`

- 변경: `gradle/libs.versions.toml`, `build.gradle.kts`, `config/checkstyle/checkstyle.xml`(새로 만듦)
- 핵심 결정
  - Error Prone 경고를 빌드 실패로 보지 않음(사용자 결정 B, `-Werror` 미사용). 선택지 A(`main`에 `-Werror`)는 Error Prone 버전을 올릴 때마다 새 검사로 빌드가 깨질 수 있는 비용이 있어 택하지 않음
  - Checkstyle 규칙 10개: `AvoidStarImport`, 이름 규칙 7개, `NeedBraces`, `EmptyCatchBlock`. 포맷 규칙은 넣지 않음. `IllegalCatch`는 Spring 전역 예외 처리 때문에 넣지 않음
  - Spotless에 `removeUnusedImports()`를 넣지 않음. Palantir Java Format이 미사용 import를 직접 잡고, 넣으면 google-java-format 의존성이 추가됨
- 검증: 위반 코드를 넣어 확인한 뒤 지움. 포맷 위반·미사용 import → `spotlessJavaCheck FAILED`, `*` import·`main`의 밑줄 메서드 이름 → `checkstyleMain FAILED`, `"a".equals(Integer)` → 경고만 나오고 빌드 성공(`main`, `test` 모두), 테스트 메서드 밑줄 이름 → 통과
- 보류: Error Prone `disableWarningsInGeneratedCode`는 어노테이션 프로세서(예: QueryDSL)를 들일 때 추가. Checkstyle `SuppressWarningsFilter`는 첫 예외가 필요할 때 추가

### 단위 4. 도메인 패키지와 경계 규칙 — done `962161b`

- 변경: `gradle/libs.versions.toml`(ArchUnit), `ticketing-core/build.gradle.kts`(테스트 의존성), `api` 인터페이스 6개, `architecture/DomainBoundaryArchTest.java`(새로 만듦)
- 사용자 결정: 경계 규칙은 공개 창구 방식(선택지 A), 도메인 사이 순환 참조 금지 포함
- 결정 근거
  - M3(이벤트) 전에 도메인끼리 직접 불러야 하는 곳이 있습니다. `auth` → `reservation`(탈퇴 시 진행 중 예약 검사, M1-3 작업 5), `reservation` → `organizer`(좌석 선점, RSV-01). 전면 금지 방식(B)으로는 이 둘을 M3 전에 구현할 수 없습니다.
  - 최상위 패키지 공개 방식(C)은 파일 위치로 공개 여부가 정해져, 실수로 최상위에 둔 클래스가 그대로 공개됩니다.
  - 순환 금지가 없으면 두 도메인이 서로 묶여 M7 분리가 불가능해집니다.
- 규칙 3개(테스트 하나당 규칙 하나, 도메인별 규칙은 `CompositeArchRule`로 묶음)
  1. 도메인 밖의 모든 클래스(다른 도메인, 루트 패키지 포함)는 그 도메인의 `api` 밖 클래스에 의존하지 않는다.
  2. `api`의 클래스는 자기 도메인의 `api` 밖 클래스에 의존하지 않는다(엔티티 노출 방지).
  3. `com.tiggle.core.(*)` 단위로 순환 참조가 없다.
- 결과로 생기는 제약: `organizer`는 `reservation`을 부를 수 없습니다. ORG-02 "회차별 판매 현황"은 `organizer`가 가진 좌석 상태로 계산해야 하며, 좌석 상태는 `organizer`가 소유하고 `reservation`이 공개 창구로 바꾸는 구조가 됩니다. M1-2에서 확정합니다.
- 검증: 위반 코드를 넣어 확인한 뒤 지움. `auth` → `reservation` 내부, 루트 → `auth` 내부는 규칙 1만 실패. `ReservationApi`가 내부 클래스 반환은 규칙 2만 실패. `reservation` ↔ `organizer` 상호 `api` 참조는 규칙 3만 실패. `auth` → `reservation.api`만 참조하면 모두 통과
- 한계: 도메인 내부 하위 패키지와 `common`은 아직 없음. `common`이 생기면 "`common`은 어떤 도메인에도 의존하지 않는다" 규칙을 같은 테스트에 추가

### 단위 5. 경계 규칙 ADR — done `07854cf`

- 구현 결과: [ADR-001](../adr/ADR-001-domain-boundary.md)을 템플릿 형식으로 썼습니다. 리뷰 제안을 받아 "운영 원칙"에 두 가지를 넣었습니다. `api`에는 인터페이스·DTO·예외만 두고 구현은 도메인 내부에 둔다는 것, `common`·`config` 같은 최상위 패키지도 규칙 1에서 도메인 밖이라는 것입니다. 내부 하위 패키지 이름은 M1에서 정하므로 적지 않았습니다.
- 검증(2026-12-17, 스크립트): 규칙 문장이 테스트 주석과 같음, 테스트 이름 3개·도메인 6개·검사 범위(`main`만)·슬라이스 패턴이 테스트와 일치, 링크 3개가 실제 파일을 가리킴, 템플릿 절 5개 모두 있음

- 목표 동작: 단위 4에서 고른 경계 규칙과 그 이유, 감수한 단점이 `docs/adr/ADR-001-domain-boundary.md`에 남는다.
- 근거: m0.md 개인 작업 2가 "규칙과 그렇게 정한 이유는 PR 설명이나 ADR에 기록"을 요구합니다. PR 설명은 머지 후 찾기 어려워 ADR로 남깁니다.
- 변경 파일: `eunhyeon/docs/adr/ADR-001-domain-boundary.md`(새로 만듦, [docs/templates/adr.md](../../../docs/templates/adr.md) 형식)
- 결정 의존: 단위 4의 결정 2개(완료)
- 나눈 근거: 문서만 바꾸는 변경은 동작 변경과 섞지 않습니다.
- 검증 항목: ADR의 규칙 문장과 단위 4 테스트의 규칙 1~3이 일치하는지 대조, 링크가 실제 파일을 가리키는지 확인

### 단위 6. springdoc-openapi 연결 — done `e662ff4`

- 구현 결과: 스펙대로 구현했습니다. 카탈로그에서 `spring-boot-starter`를 `spring-boot-starter-web`으로 바꾸고, springdoc 항목은 버전을 직접 적는 항목들 아래에 두었습니다(BOM 주석 아래에 두면 주석과 맞지 않음).
- 검증(2026-12-17)
  1. 통과: 웹 스타터만 바꾼 상태에서 `OpenApiDocsTest` 2개가 `Status expected:<200> but was:<404>`로 실패(다른 오류 아님)
  2. 통과: springdoc 추가 후 `./gradlew build` 종료 코드 0. `OpenApiDocsTest` 2, `DomainBoundaryArchTest` 3, `TicketingCoreApplicationTests` 1, 모두 failures=0
  3. 통과: `springdoc-openapi-starter-webmvc-ui:2.8.17`, `spring-boot:3.5.16`(`dependencyInsight`)
  4. 통과: `bootRun` 후 `curl` → `/v3/api-docs` 200 `application/json`, `/swagger-ui/index.html` 200 `text/html`(본문에 `Swagger UI`). 앱 종료 후 8080 포트 비었고 Gradle 프로세스도 남지 않음
  5. 통과: `DomainBoundaryArchTest` 3개 그대로 통과
  6. 통과: 변경은 `eunhyeon/` 안에만 있음, `git diff --check` 통과

- 목표 동작: 앱을 띄우면 `/v3/api-docs`가 200으로 OpenAPI 문서를 돌려주고, `/swagger-ui/index.html`에서 Swagger UI가 열린다.
- 근거: m0.md 개인 작업 3. 확인 방법은 "`/v3/api-docs`가 200을 돌려주는지 확인하는 테스트, Swagger UI 접속"입니다. `specs/`의 공용 OpenAPI 명세(공용 작업 3)가 생기면 이 출력과 대조하는 데도 씁니다.
- 버전: springdoc-openapi `2.8.17`(Maven Central의 2.8.x 최신, 2026-12-17 확인). springdoc 2.8.x가 Spring Boot 3.5용 계열입니다. Spring Boot 3.5.16과 함께 동작하는지는 구현 첫 단계(빌드)에서 확인하고, 안 되면 멈추고 보고합니다.
- 설계
  - 웹 서버가 있어야 문서 경로가 열리므로 `spring-boot-starter`를 `spring-boot-starter-web`으로 바꿉니다. `spring-boot-starter-web`이 `spring-boot-starter`를 포함하므로 카탈로그에서 `spring-boot-starter` 항목은 지웁니다.
  - 의존성 `springdoc-openapi-starter-webmvc-ui` 하나만 추가합니다. 경로는 기본값(`/v3/api-docs`, `/swagger-ui/index.html`)을 그대로 씁니다. m0.md가 이 경로를 확인 방법으로 적었기 때문입니다.
  - 문서 제목·버전 같은 정보 설정과 설정 클래스는 만들지 않습니다. 아직 API가 하나도 없어 보여 줄 내용이 없고, M1-1에서 첫 API를 만들 때 함께 정합니다.
  - 운영 환경에서 Swagger를 끌지는 정하지 않습니다. 실행 환경(profile) 구분이 생기는 단계(M6 이후)에서 다룹니다.
- 변경 파일
  - 비문서: `gradle/libs.versions.toml`, `ticketing-core/build.gradle.kts`
  - 테스트: `ticketing-core/src/test/java/com/tiggle/core/OpenApiDocsTest.java`(새로 만듦). `@SpringBootTest` + MockMvc로 두 경로를 호출합니다.
- 테스트: 새로 추가. 수정 전 실패를 두 단계로 확인합니다. 웹 스타터 없이 돌리면 404가 아니라 MockMvc를 만들지 못하는 오류로 실패해 근거가 되지 않기 때문입니다.
  1. `spring-boot-starter-web`만 먼저 바꾸고 테스트를 돌려 두 경로가 404로 실패하는 것을 확인합니다.
  2. springdoc을 추가한 뒤 통과하는 것을 확인합니다.
  - `/v3/api-docs` → 200, `Content-Type`이 JSON, 응답에 `openapi` 필드가 있음
  - `/swagger-ui/index.html` → 200, `Content-Type`이 HTML, 본문에 `Swagger UI`가 있음
- 결정 의존: 없음
- 나눈 근거: 의존성과 그 동작을 확인하는 테스트는 나누면 안 되는 경우라 한 단위로 둡니다.
- 앞으로의 영향: M1-1에서 Spring Security를 넣으면 기본 설정이 두 경로를 막습니다. 이 단위의 테스트가 그때 실패해서 허용 경로 설정을 빠뜨리지 않게 해 줍니다.
- 검증 항목
  1. 웹 스타터만 바꾼 상태: 새 테스트가 404로 실패(다른 오류가 아님을 로그로 확인)
  2. 의존성 추가 후: `./gradlew build` 종료 코드 0, `OpenApiDocsTest` 2개를 포함한 전체 테스트 통과(테스트 결과 XML)
  3. 해석 버전: `springdoc-openapi-starter-webmvc-ui` 2.8.17, `spring-boot` 3.5.16 그대로(`dependencyInsight`)
  4. 실제 실행: `./gradlew :ticketing-core:bootRun`으로 띄운 뒤 `curl`로 `/v3/api-docs`, `/swagger-ui/index.html`이 200인지 확인하고 앱을 끔. 끈 뒤 8080 포트를 쓰는 프로세스가 남지 않았는지 확인
  5. `DomainBoundaryArchTest` 3개가 그대로 통과
  6. 변경이 `eunhyeon/` 안에만 있고 `git diff --check` 통과

### 단위 7. Docker Compose 인프라 — done `1c45f93`

- 구현 결과: 스펙대로 구현했습니다. 구현하면서 두 가지를 바꿨습니다.
  - 호스트 포트를 `POSTGRES_PORT`, `REDIS_PORT`, `KAFKA_PORT` 환경 변수로 바꿀 수 있게 했습니다(기본값은 스펙과 같음). 검증하던 기기에서 9092를 다른 Kafka가 쓰고 있었습니다. 앱이 기본값으로 그쪽에 붙으면 엉뚱한 브로커로 UP이 나오므로, 단위 8의 앱 설정도 같은 변수를 읽게 합니다.
  - Kafka가 호스트에 알려 주는 주소를 `localhost` 대신 `127.0.0.1`로 적었습니다. 포트를 IPv4에만 열었으므로 주소도 맞춥니다.
- 검증(2026-12-17, Docker 29.8.1, Compose v5.5.1, `KAFKA_PORT=19092`)
  1. 통과: `docker compose config --quiet`, profile 없이 서비스 목록 빈 값
  2. 통과: `db`, `redis`, `kafka` 각각 그 서비스 하나만 healthy
  3. 통과: `all`로 세 개 모두 healthy
  4. 통과: PostgreSQL `17.12`, Redis `PONG`, Kafka 토픽 생성·목록 확인·삭제. 호스트 `127.0.0.1:19092` 접속 가능. 호스트 앱의 실제 Kafka 연결은 단위 8에서 확인
  5. 통과: 포트 `127.0.0.1:5432`, `127.0.0.1:6379`, `127.0.0.1:19092`
  6. 통과: `down -v` 후 이 프로젝트의 컨테이너·볼륨 0개, 다른 프로젝트 컨테이너는 그대로
  7. 통과: 아래 빌드 확인 참고

- 목표 동작: `eunhyeon/`에서 `docker compose --profile <이름> up -d`로 PostgreSQL, Redis, Kafka 중 필요한 것만 띄우고, 각 컨테이너가 healthy가 된다.
- 근거: m0.md 개인 작업 4. 이 단위는 인프라만 다루고, 앱 연결과 `/actuator/health` 확인은 단위 8에서 합니다.
- 버전
  - PostgreSQL `postgres:17-alpine`: 공용 작업 6(메이저 버전 결정)이 아직 끝나지 않아, 먼저 머지된 PR(#1)이 쓴 17을 따릅니다. 팀 결정이 다르면 이 줄만 바꿉니다. PR 본문에도 적습니다.
  - Redis `redis:7.4-alpine`: 저장소 README의 Redis 7
  - Kafka `apache/kafka:3.9.2`: README의 Kafka 3.9(KRaft). Spring Boot 3.5.16이 관리하는 `kafka-clients`도 3.9.2라 클라이언트와 브로커 버전을 맞춥니다.
- 설계
  - 파일은 `eunhyeon/compose.yaml` 하나입니다(Compose v2 기본 파일 이름).
  - profile: `db`, `redis`, `kafka`, 그리고 셋을 한 번에 띄우는 `all`. 모든 서비스에 profile을 붙여서 profile 없이 `up`하면 아무것도 뜨지 않습니다.
  - healthcheck: PostgreSQL `pg_isready`, Redis `redis-cli ping`, Kafka `kafka-broker-api-versions.sh`
  - 포트는 기본값(5432, 6379, 9092)을 쓰고 `localhost`에만 엽니다(`127.0.0.1:` 바인딩). 같은 네트워크의 다른 기기에서 접속하지 못하게 하기 위해서입니다.
  - DB 계정은 로컬 전용 기본값을 두고 환경 변수로 바꿀 수 있게 합니다(`${POSTGRES_PASSWORD:-tiggle}` 형식). `.env` 파일은 만들지 않습니다. (이 결정은 단위 10에서 바꿨습니다. M0 완료 조건 "`docker compose up`"을 맞추려고 `.env.example`을 둡니다.)
  - PostgreSQL 데이터는 이름 있는 볼륨에 둡니다. `down -v`로 지웁니다.
  - Kafka는 KRaft 단일 노드(broker와 controller 겸용)이고, 호스트에서 `localhost:9092`로 접속합니다.
- 변경 파일: `compose.yaml`(새로 만듦)
- 테스트: 자동 테스트는 추가하지 않습니다. Compose 파일은 Gradle 빌드가 읽지 않으므로 아래 검증 항목을 명령으로 확인합니다.
- 결정 의존: 공용 작업 6(PostgreSQL 버전). 위 버전 항목처럼 임시로 17을 씁니다.
- 나눈 근거: 인프라만으로 검증이 끝나고(컨테이너 healthy), 앱 설정이 바뀌지 않아 기존 빌드에 영향이 없습니다. 실패하면 원인이 Compose인지 앱인지 갈라 볼 수 있습니다.
- 검증 항목
  1. `docker compose config --quiet` 통과, profile 없이 `docker compose config --services`가 빈 목록
  2. `--profile db`, `--profile redis`, `--profile kafka` 각각 띄웠을 때 그 서비스 하나만 뜨고 healthy(`docker compose ps`)
  3. `--profile all`로 세 개가 모두 healthy
  4. 접속 확인: `psql`로 `select version()` 결과가 17.x, `redis-cli ping` → `PONG`, Kafka에 토픽 하나를 만들고 목록에서 확인한 뒤 지움
  5. 포트가 `127.0.0.1`에만 열림(`docker compose ps`의 포트 열)
  6. `docker compose --profile all down -v` 후 컨테이너와 볼륨이 남지 않음
  7. `./gradlew build` 그대로 통과, 변경이 `eunhyeon/` 안에만 있고 `git diff --check` 통과

### 단위 8. 앱의 인프라 연결과 헬스 체크 — done `2eed2d5`

- 구현 결과: 스펙대로 구현했습니다. 구현하면서 바꾼 점은 아래와 같습니다.
  - 앱 접속 정보는 Compose와 같은 환경 변수(`POSTGRES_*`, `REDIS_PORT`, `KAFKA_PORT`)를 읽고, 주소는 `127.0.0.1`로 적었습니다(단위 7과 맞춤).
  - Kafka 헬스 체크는 `@ConditionalOnEnabledHealthIndicator("kafka")`로 켭니다. DB, Redis와 같은 `management.health.<이름>.enabled` 속성 하나로 켜고 끄기 위해서입니다. 대기 시간은 요청과 API 모두 3초, 닫을 때 1초입니다.
  - "Docker를 끈 상태에서 테스트" 대신 인프라 포트를 아무도 쓰지 않는 포트(1)로 돌려 테스트했습니다. Docker를 끄면 다른 프로젝트 컨테이너도 멈추기 때문입니다.
  - Kafka가 없을 때 DOWN이 되는지를 자동 테스트에 넣었습니다(`spring.kafka.bootstrap-servers=127.0.0.1:1`). 브로커 없이 확인할 수 있어서입니다.
- 검증(2026-12-17, `KAFKA_PORT=19092`, 9092에는 다른 프로젝트의 Kafka가 떠 있음)
  1. 통과: actuator 추가 전 `HealthEndpointTest` 2개가 `404`로 실패
  2. 통과: `POSTGRES_PORT=1 REDIS_PORT=1 KAFKA_PORT=1 ./gradlew build` 종료 코드 0. 테스트 8개 모두 통과(헬스 2, OpenAPI 2, 경계 규칙 3, 컨텍스트 로딩 1)
  3. 통과: profile `db`, `redis`, `kafka`, `all` 각각 `status: UP`, 구성 요소에 띄운 인프라만 있음
  4. 통과: 컨테이너를 멈추면 그 구성 요소와 전체가 DOWN, HTTP 503. DOWN이 나오기까지 Kafka 4초, PostgreSQL 31초, Redis 60초. 9092의 다른 Kafka가 떠 있는데도 Kafka가 DOWN이 됐으므로 앱은 `KAFKA_PORT`를 따릅니다.
  5. 통과: 응답에 주소·버전·예외 같은 상세 정보 없음(자동 테스트에서 `details` 없음 확인)
  6. 통과: 끝난 뒤 8080 포트 비었고 이 프로젝트의 컨테이너·볼륨 0개
  7. 통과: 해석 버전 actuator 3.5.16, spring-kafka 3.3.16, kafka-clients 3.9.2, PostgreSQL 드라이버 42.7.11, Lettuce 6.6.0, HikariCP 6.3.3(모두 Spring Boot BOM). 변경은 `eunhyeon/` 안에만 있고 `git diff --check` 통과
- 측정: 앱 시작 9.9초(인프라 연결 전, 단독 실행). 단위 6 시점 `bootRun` 3초보다 늘었습니다.

- 목표 동작: 단위 7로 띄운 인프라에 앱을 연결하고, 같은 이름의 Spring profile로 앱을 띄우면 `/actuator/health`가 UP이며 띄운 인프라가 구성 요소로 보인다.
  - 예: `docker compose --profile db up -d` 후 `SPRING_PROFILES_ACTIVE=db ./gradlew :ticketing-core:bootRun` → `status: UP`, 구성 요소에 `db`
- 근거: m0.md 개인 작업 4의 확인 방법("profile별로 띄운 뒤 앱의 헬스 체크(`/actuator/health`)가 UP인지 확인").
- 설계
  - 의존성: `spring-boot-starter-actuator`, `spring-boot-starter-jdbc`와 PostgreSQL 드라이버, `spring-boot-starter-data-redis`, `spring-kafka`. 모두 Spring Boot BOM이 버전을 정합니다. JPA와 Flyway는 테이블이 생기는 M1에서 넣습니다.
  - 연결 정보는 `application.yml`에 로컬 기본값으로 두고 환경 변수로 바꿀 수 있게 합니다.
  - Spring profile 이름을 Compose profile과 같게 둡니다(`db`, `redis`, `kafka`, 그리고 셋을 묶은 그룹 `all`). 기본 상태에서는 인프라 헬스 체크를 꺼 두고, 해당 profile을 켜면 그 인프라의 헬스 체크를 켭니다. 띄우지 않은 인프라 때문에 전체 상태가 DOWN이 되는 것을 막기 위해서입니다.
  - Spring Boot에는 Kafka 헬스 체크가 없습니다. 그래서 `kafka` profile에서만 켜지는 헬스 체크 클래스 하나를 직접 만듭니다. 브로커에 클러스터 정보를 묻고, 정해진 시간(3초) 안에 답이 없으면 DOWN입니다. 위치는 `com.tiggle.core.config`입니다(도메인 밖, ADR-001의 규칙 1을 지킴).
  - 응답에는 구성 요소 이름과 상태만 보이고 상세 정보(주소, 버전)는 숨깁니다(`show-components: always`, `show-details: never`).
- 변경 파일
  - 비문서: `gradle/libs.versions.toml`, `ticketing-core/build.gradle.kts`, `ticketing-core/src/main/resources/application.yml`(새로 만듦), `ticketing-core/src/main/java/com/tiggle/core/config/KafkaHealthIndicator.java`(새로 만듦)
  - 테스트: `ticketing-core/src/test/java/com/tiggle/core/HealthEndpointTest.java`(새로 만듦)
- 테스트: 인프라 없이 도는 테스트만 추가합니다. Docker가 필요한 연결 테스트(Testcontainers)는 개인 작업 6의 스파이크 후보이므로 이 단위에 넣지 않습니다.
  - 기본 상태(profile 없음)에서 `/actuator/health`가 200, `status`가 UP, 구성 요소에 `db`, `redis`, `kafka`가 없음
  - 기존 테스트(컨텍스트 로딩, OpenAPI 문서, 경계 규칙)가 인프라 없이 그대로 통과. 앱이 시작할 때 DB나 Redis에 바로 접속하지 않는다는 것을 보여 줍니다.
- 결정 의존: 단위 7
- 나눈 근거: 앱 의존성과 설정, 헬스 체크는 서로 없으면 확인할 수 없어 한 단위로 둡니다. Compose(단위 7)와는 나눕니다.
- 앞으로의 영향
  - M1에서 JPA·Flyway를 넣으면 앱이 시작할 때 DB에 접속하므로, 그때부터는 테스트에 Testcontainers가 필요합니다.
  - M1-1에서 Spring Security를 넣으면 `/actuator/health`도 허용 경로에 넣어야 합니다. 이 단위의 테스트가 그것을 알려 줍니다.
- 검증 항목
  1. 수정 전 실패: 새 테스트를 먼저 만들고 의존성 없이 돌려 404로 실패
  2. `./gradlew build` 종료 코드 0, 테스트 결과 XML에서 전체 통과. Docker를 끈 상태에서 돌려 인프라 없이 통과하는지 확인
  3. profile별 실제 확인: `db`, `redis`, `kafka`, `all` 각각 Compose로 띄우고 같은 profile로 앱을 띄워 `curl /actuator/health` → `UP`, 구성 요소에 띄운 인프라만 있음
  4. 실패 확인: `kafka` profile로 앱을 띄운 상태에서 Kafka 컨테이너만 멈추면 `kafka`가 DOWN, 전체가 DOWN(503). DB도 같은 방법으로 확인
  5. 응답에 주소·버전 같은 상세 정보가 없음
  6. 끝난 뒤 8080 포트와 컨테이너, 볼륨이 남지 않음
  7. `DomainBoundaryArchTest` 통과, 해석 버전(`dependencyInsight`)이 Spring Boot BOM 값, 변경이 `eunhyeon/` 안에만 있고 `git diff --check` 통과

### 단위 9. GitHub Actions 워크플로 — done `efa4ebb`(반대 방향 경로 필터만 머지 뒤 확인)

- 구현 결과: 스펙대로 구현했습니다. 바꾼 점은 없습니다.
- 검증(2026-12-18)
  1. 통과: `actionlint` 1.7.12(Docker) 오류 0건. 다만 actionlint는 이번에 쓴 최신 메이저 액션의 입력 이름을 검사하지 못합니다(일부러 넣은 `java-versin` 오타를 놓침, 표현식 오타는 잡음). 그래서 입력 이름은 각 액션의 `action.yml`(v7, v6, v6, v7 태그)에서 직접 확인했습니다. `setup-gradle@v6`의 `validate-wrappers` 기본값이 `true`인 것도 같은 파일에서 확인했습니다.
  2. 통과: `git archive HEAD eunhyeon`을 `eclipse-temurin:21`(JDK 21.0.13) 컨테이너에서 `./gradlew build --no-daemon` 종료 코드 0, 테스트 8개 통과. `gradlew` 권한이 `-rwxrwxr-x`로 꺼내져 `chmod` 없이 실행됨
  3. 통과(2026-12-29, PR #8): `eunhyeon CI`가 `pull_request`로 실행되어 성공(1분 14초). `Set up Gradle`(래퍼 검사 포함)과 `Build` 단계 성공, `chmod` 없이 `gradlew` 실행됨
  4. 일부 통과(2026-12-29): PR #8의 커밋에서 실행된 워크플로는 `eunhyeon CI` 하나뿐이고 다른 팀원 워크플로는 돌지 않음. 반대 방향은 `main` 머지 뒤 다른 팀원 PR에서 확인합니다(대기).
  5. 통과: 새 파일은 `.github/workflows/eunhyeon.yml` 하나, 줄바꿈 LF, `git diff --check` 통과

- 목표 동작: `eunhyeon/`나 이 워크플로 파일을 바꾼 PR(대상 `main`)에서만 `./gradlew build`가 자동으로 돌고, 다른 폴더만 바꾼 PR에서는 돌지 않는다. `main`에 머지된 뒤에도 같은 조건으로 한 번 더 돈다.
- 근거: m0.md 개인 작업 5. 파일 위치는 m0.md가 정한 루트 `.github/workflows/eunhyeon.yml`입니다. 공용 영역이지만 m0.md가 지정한 위치라 이 파일 하나만 만듭니다.
- 버전(2026-12-17 GitHub 최신 릴리스 확인): `actions/checkout@v7`, `actions/setup-java@v6`(Temurin 21), `gradle/actions/setup-gradle@v6`, `actions/upload-artifact@v7`
- 설계
  - 트리거: `pull_request`(대상 `main`)와 `push`(`main`), 둘 다 `paths: eunhyeon/**, .github/workflows/eunhyeon.yml`. 손으로 다시 돌릴 수 있게 `workflow_dispatch`도 둡니다.
  - 권한은 `contents: read`만 줍니다. 같은 PR에 새 커밋이 오면 이전 실행을 취소합니다(`concurrency`).
  - 작업 폴더는 `eunhyeon`, 실행 명령은 로컬과 같은 `./gradlew build`입니다. 테스트가 인프라 없이 돌므로(단위 8) DB나 Docker 서비스를 두지 않습니다.
  - `setup-gradle`이 Gradle 래퍼 jar를 기본으로 검사하고 캐시를 맡습니다. `gradlew`는 100755로 커밋돼 있어 `chmod` 단계를 두지 않습니다(단위 1). 이 둘이 실제로 맞는지 CI에서 확인합니다.
  - 실패하면 테스트·Checkstyle 리포트를 아티팩트로 올립니다. 시간 제한은 15분입니다.
- 변경 파일: `.github/workflows/eunhyeon.yml`(새로 만듦, `eunhyeon/` 밖)
- 테스트: 자동 테스트는 추가하지 않습니다. 워크플로 자체를 검사하고, 리눅스에서 같은 명령이 통과하는지 미리 확인합니다.
- 결정 의존: 공용 작업 1(원격 저장소). 원격 `tiggle-project/tiggle-backend`가 있고 다른 팀원의 CI가 돌고 있어 충족됐습니다.
- 나눈 근거: 파일 하나로 검증이 끝나는 동작 하나입니다.
- 앞으로의 영향: M1에서 Testcontainers를 넣으면 CI 러너(ubuntu)의 Docker를 쓰게 됩니다. 그때 시간 제한과 캐시를 다시 봅니다.
- 검증 항목
  1. 워크플로 문법: `actionlint`(Docker 이미지)로 오류 0건
  2. 리눅스 빌드 사전 확인: 커밋된 내용만 꺼내 `eclipse-temurin:21` 컨테이너에서 `./gradlew build` 종료 코드 0. 6절의 "미실행: 리눅스 CI 빌드"를 여기서 1차로 채웁니다.
  3. 실제 CI(push 후, 사용자 허락을 받은 뒤): 내 PR에서 `eunhyeon CI`가 실행되어 통과, 래퍼 검사 단계 통과
  4. 경로 필터: 내 PR의 실행 기록에 이 워크플로만 있고 다른 팀원 워크플로는 돌지 않음. 반대 방향(다른 폴더만 바꾼 PR에서 안 도는 것)은 이 파일이 `main`에 들어간 뒤의 다른 팀원 PR에서 확인하고 결과를 여기 적습니다. 확인용 PR을 따로 만들지 않습니다.
  5. 변경이 `.github/workflows/eunhyeon.yml` 하나뿐이고 `git diff --check` 통과

### 단위 10. M0 완료 조건에 맞춘 Compose 기본 profile — done `8c8a7d9`

- 구현 결과: 스펙대로 구현했습니다. 바꾼 점은 없습니다. 확인하지 못했던 전제는 검증 3에서 확인했습니다. `.env`에 `COMPOSE_PROFILES=all`이 있어도 명령줄 `--profile db`가 그 값을 대신합니다(합쳐지지 않음). 그래서 사용법을 바꾸지 않습니다.
- 검증(2026-12-18, Docker 29.8.1, Compose v5.5.1, `KAFKA_PORT=19092`, 9092에는 다른 프로젝트의 Kafka가 떠 있음)
  1. 통과: `.env` 없이 `docker compose config --services` 빈 목록
  2. 통과: `.env`가 있을 때 `config --services`가 `kafka postgres redis`, `docker compose up -d --wait`로 셋 모두 healthy, `SPRING_PROFILES_ACTIVE=all`로 띄운 앱의 `/actuator/health` 200, `status: UP`, 구성 요소 `db`, `redis`, `kafka` 모두 UP
  3. 통과: `.env`가 있을 때 `--profile db`의 `config --services`가 `postgres` 하나, `up -d --wait` 뒤 `docker compose ps`에 `postgres=healthy` 하나
  4. 통과: `.env`는 루트 `.gitignore:23`으로 무시, `.env.example`은 무시되지 않음
  5. 통과: 끝난 뒤 임시 `.env` 없음, 이 프로젝트의 컨테이너·볼륨 0개, 8080 비어 있음, 다른 프로젝트 컨테이너 3개는 그대로
  6. 통과: `./gradlew build --no-daemon` 종료 코드 0, 변경이 `eunhyeon/` 안에만 있고 `git diff --check` 통과

- 목표 동작: `eunhyeon/.env.example`을 `.env`로 복사하면 `docker compose up -d` 하나로 PostgreSQL, Redis, Kafka가 모두 뜨고, `docker compose --profile <이름> up -d`로 필요한 것만 띄우는 동작(단위 7)은 그대로 유지된다.
- 근거
  - m0.md 완료 조건: "`docker compose up`으로 앱과 의존 인프라가 뜨고". 단위 7은 모든 서비스에 profile을 붙여, profile 없이 `up`하면 아무것도 뜨지 않습니다. 개인 작업 4(profile로 필요한 것만)와 완료 조건(profile 없이 전부)을 함께 만족시키려는 단위입니다.
  - 앱은 Compose에 넣지 않고 지금처럼 Gradle(`bootRun`)로 띄웁니다. m0.md 개인 작업 4가 "인프라를 띄우고, 앱이 그 인프라에 연결"로 둘을 나눠 적었고, 앱 이미지 빌드는 M0의 다른 작업 어디에도 없어서입니다.
- 설계
  - `eunhyeon/.env.example`을 새로 만들고 `COMPOSE_PROFILES=all` 한 줄을 둡니다. Compose는 `compose.yaml`과 같은 폴더의 `.env`를 읽고, `COMPOSE_PROFILES`가 있으면 `--profile` 없이도 그 profile을 켭니다.
  - `.env` 자체는 커밋하지 않습니다. 루트 `.gitignore`가 `.env`를 막고 `.env.example`만 허용하므로 그 규칙을 따릅니다. 그래서 복사 한 번(`cp .env.example .env`)이 필요합니다.
  - 포트와 계정(`*_PORT`, `POSTGRES_*`)은 `.env.example`에 주석으로만 적습니다. 기본값을 `compose.yaml`과 `application.yml` 두 곳 외에 한 곳 더 늘리지 않기 위해서입니다. 바꿀 때만 주석을 풀어 씁니다. 앱은 `.env`를 읽지 않으므로, 포트를 바꾸면 앱을 띄울 때도 같은 환경 변수를 줘야 한다는 점을 주석에 적습니다.
  - `compose.yaml` 머리 주석에 `.env` 사용법 한 줄을 더합니다. 서비스 정의는 바꾸지 않습니다.
  - 단위 7 설계의 "`.env` 파일은 만들지 않습니다"를 이 단위로 바꿉니다. 단위 7을 구현한 뒤 완료 조건과 맞지 않는 점을 찾아 바꾸는 것이고, 바꾼 이유를 단위 7에도 한 줄 남깁니다.
- 변경 파일: `.env.example`(새로 만듦), `compose.yaml`(주석만), 이 핸드오프
- 테스트: 자동 테스트는 추가하지 않습니다. Gradle 빌드가 읽지 않는 파일이라 아래 명령으로 확인합니다.
- 결정 의존: 없음
- 나눈 근거: 완료 조건 하나를 맞추는 변경이고, 앱 코드와 CI에 영향이 없습니다.
- 확인하지 못한 전제: `.env`의 `COMPOSE_PROFILES`가 있을 때 명령줄 `--profile db`가 그 값을 대신하는지(둘이 합쳐지지 않는지)는 아직 직접 돌려 보지 않았습니다. 검증 3에서 확인합니다. 합쳐진다면 `--profile` 대신 `COMPOSE_PROFILES=db docker compose up -d`(셸 변수가 `.env`보다 우선)로 사용법을 바꾸고, 그 결과를 이 절에 적습니다.
- 검증 항목(검증은 임시 `.env`로 하고 끝나면 지웁니다)
  1. `.env`가 없을 때: `docker compose config --services`가 빈 목록(단위 7 동작 그대로)
  2. `.env`가 있을 때: `docker compose up -d`로 세 서비스 모두 healthy, 같은 상태에서 `SPRING_PROFILES_ACTIVE=all`로 앱을 띄워 `/actuator/health` UP, 구성 요소 `db`, `redis`, `kafka`
  3. `.env`가 있을 때: `docker compose --profile db up -d`로 PostgreSQL 하나만 뜸(`docker compose ps`)
  4. `git check-ignore`로 `.env`는 무시되고 `.env.example`은 추적 대상인지 확인
  5. 끝난 뒤 임시 `.env`, 이 프로젝트의 컨테이너·볼륨, 8080 포트가 남지 않음. 다른 프로젝트 컨테이너는 그대로
  6. `./gradlew build` 그대로 통과, 변경이 `eunhyeon/` 안에만 있고 `git diff --check` 통과

### 단위 11. Kafka 클라이언트 생성 실패도 DOWN으로 처리 — done(PR #8 리뷰 반영)

- 계기: PR #8의 CodeRabbit 지적. 브로커 주소가 해석할 수 없는 호스트면 `AdminClient.create()`가 `KafkaException`을 던지는데, 이 호출이 `try` 밖에 있어 헬스 응답이 DOWN이 아니라 오류로 끝난다는 내용입니다.
- 확인: 재현 테스트(`spring.kafka.bootstrap-servers=broker.invalid:9092`)를 먼저 써서 `KafkaException: Failed to create new KafkaAdminClient`로 실패하는 것을 봤습니다. 기존 테스트(`127.0.0.1:1`)는 생성 뒤의 연결 실패만 봐서 이 경로를 잡지 못했습니다.
- 변경: `KafkaHealthIndicator.health()`에서 클라이언트 생성을 `try`로 감싸 실패하면 DOWN을 돌려줍니다. 확인 로직은 private `check()`로 옮겼고 닫는 동작은 그대로입니다. `HealthEndpointTest`에 `WithKafkaProfileAndUnresolvableBroker`를 추가했습니다.
- 검증(2026-12-29): `POSTGRES_PORT=1 REDIS_PORT=1 KAFKA_PORT=1 ./gradlew build --no-daemon` 종료 코드 0, 테스트 9개 failures=0, errors=0. `git diff --check` 통과

## 6. 검증 상태

2026-12-17, HEAD `1c45f93` + 단위 8 작업 트리, 로컬(Windows, JDK 21.0.10, Git Bash) 기준입니다. 단위별 위반 주입 검증은 5절에 있습니다.

- 통과: `cd eunhyeon && ./gradlew build --no-daemon`(빌드 폴더를 지운 뒤) → `BUILD SUCCESSFUL`, 종료 코드 0. `checkstyleMain`, `spotlessCheck` 실행, `checkstyleTest` SKIPPED
- 통과: 테스트 결과 XML `TicketingCoreApplicationTests` tests=1, `DomainBoundaryArchTest` tests=3, `OpenApiDocsTest` tests=2, `HealthEndpointTest` tests=2, 모두 failures=0, errors=0, skipped=0
- 통과: `bootRun` 실행 후 `/v3/api-docs`, `/swagger-ui/index.html` 200
- 통과: Compose profile별로 띄운 뒤 같은 Spring profile로 앱을 띄워 `/actuator/health` UP, 컨테이너 정지 시 DOWN(503)
- 통과(단위 1 시점): Spring Boot 해석 버전 3.5.16, 클래스 major version 65(Java 21), `gradlew` 100755, `gradlew.bat` CRLF, 커밋 내용만 빈 폴더에 꺼내 빌드 성공
- 통과: 리눅스 컨테이너(`eclipse-temurin:21`) 빌드(단위 9 검증 2)
- 통과: `.env`를 둔 상태에서 profile 없이 `docker compose up -d`로 셋 모두 healthy, 앱 헬스 UP(단위 10 검증 2)
- 통과(2026-12-29, rebase 뒤 HEAD `26249b4`): `POSTGRES_PORT=1 REDIS_PORT=1 KAFKA_PORT=1 ./gradlew clean build --no-daemon` 종료 코드 0, 테스트 8개 failures=0, errors=0
- 통과(2026-12-29): PR #8에서 실제 GitHub Actions `eunhyeon CI` 성공
- 미실행: 다른 폴더만 바꾼 PR에서 이 워크플로가 돌지 않는지(`main` 머지 뒤 확인)

## 7. 남은 위험과 다음 작업

- 위험: Error Prone 경고는 빌드를 막지 않습니다(결정 B). 경고가 생기면 빌드 로그에서 직접 봐야 합니다.
- 위험: 좌석 상태를 `organizer`가 소유하는 구조(단위 4의 제약)가 M1-2 설계와 맞지 않으면 경계 규칙을 다시 봐야 합니다.
- 위험: `@AutoConfigureMockMvc`가 붙은 테스트와 붙지 않은 테스트는 Spring 컨텍스트를 따로 띄웁니다(지금 테스트 로그 기준 3개: 기본, MockMvc, Kafka profile. `OpenApiDocsTest`는 MockMvc 컨텍스트를 같이 씀). M1에서 Testcontainers가 붙으면 컨테이너 연결도 두 번 생기므로, 테스트 설정을 하나로 맞추거나 공통 테스트 기반 클래스를 둡니다.
- 위험: 인프라가 죽었을 때 헬스 응답이 늦습니다(PostgreSQL 31초, Redis 60초). 연결 풀 대기(Hikari 30초)와 Redis 명령 대기(Lettuce 60초)의 기본값 때문입니다. 실제 요청의 대기 시간도 같이 바뀌므로, Redis와 DB를 실제로 쓰는 M1에서 값을 정합니다.
- 다음 작업: 5절 단위 9·10 커밋과 M0 PR, 그다음 [m0.md](../../../docs/milestones/m0.md) 개인 작업 6(기술 입문 스파이크)

## 8. 바로 다음 채팅 작업 (pending)

- PR #8 리뷰와 머지 대기. CodeRabbit 지적 1건은 단위 11로 반영했습니다. M1-1은 [m1-1-handoff.md](m1-1-handoff.md)에서 이어 갑니다. 개인 작업 6(스파이크)은 M1-1 단위 1(Testcontainers) 결과를 시연 재료로 씁니다.
