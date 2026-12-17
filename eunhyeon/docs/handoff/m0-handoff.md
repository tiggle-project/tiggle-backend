# M0 기반 준비 핸드오프 (은현)

> GitHub Issue가 아직 없어 `issue-{번호}-handoff.md` 대신 이 이름을 씁니다. 이슈가 생기면 `issue-{번호}-handoff.md`로 이름을 바꾸고 링크를 고칩니다.

## 0. 참조 문서

- [docs/harness/README.md](../../../docs/harness/README.md): Tiggle 적용 사항(경로, 핸드오프 추적). 읽고 적용.
- [handoff_convention.md](../../../docs/harness/personal_convention/handoff_convention.md): 이 문서의 구조, 작업 단위 설계, 계획 승인 절차, 크기 관리. 읽고 적용.
- [work_scope_convention.md](../../../docs/harness/personal_convention/work_scope_convention.md): 한 채팅 한 단위, `git diff --check`, 보고 형식. 읽고 적용.
- [docs/milestones/m0.md](../../../docs/milestones/m0.md): 개인 작업 1~6의 목표와 확인 방법. 읽음.
- [eunhyeon/README.md](../../README.md): 권장 모듈 구성과 도메인 구분(`auth`, `organizer`, `reservation`, `payment`, `coupon`, `audit`). 단위 4의 도메인 목록 기준.
- 없는 참조: `AGENTS.md`, `testing_convention.md`, `comment-style.md`(harness README "아직 없는 참조 대상"대로 건너뜀).
- 참고만 한 구성: `siyeong/`, `yuseong/`(머지됨). 복사하지 않음.

## 1. 이슈와 브랜치

- Issue: 없음(2026-12-17 `gh issue list` 결과 0건, 실제 확인)
- 브랜치: `feat/eunhyeon-m0`, 작업 위치 `C:\tiggle`
- 시작 HEAD: `69bebee`
- 기록 시점 HEAD: `ee10a50`(단위 5). 이 문서를 고친 커밋은 이 값보다 하나 뒤입니다. 원격에 push하지 않음, PR 없음(로컬 판단)
- 단위별 커밋: 단위 1 `e07a543`, 단위 2 `fb5a02d`, 단위 3 `c9cd9df`, 단위 4 `d346503`, 핸드오프 정리 `3db1ebf`, 단위 5 `ee10a50`

## 2. 목표와 범위

- 범위: M0 개인 작업 1(Gradle 멀티모듈 골격), 개인 작업 2(도메인 패키지와 경계 규칙), 그리고 개인 작업 2보다 앞에 둔 린트 도구 연결(m0.md에 없는 항목, 사용자 요청)
- 이후 범위: 개인 작업 3~6(springdoc, Docker Compose, GitHub Actions, 스파이크)은 단위를 추가해 이어서 진행합니다.
- 제외: 루트 공용 영역과 다른 팀원 폴더 수정, `docs/progress.md` 갱신(공용 파일이라 PR 단계에서 따로 확인)

## 3. 프로젝트 맥락

Tiggle은 이후 `mock-pg`(M3), `notification-service`(M7), `settlement-batch`(M10) 같은 모듈이 늘어납니다. 지금은 `ticketing-core` 하나만 두되, 모듈을 추가할 틀(`settings.gradle.kts`의 `include`), 모듈 공통 설정을 한 곳에 두는 틀(루트 `build.gradle.kts`), 버전을 한 곳에서 관리하는 틀(`gradle/libs.versions.toml`)을 먼저 만듭니다. `ticketing-core`는 도메인을 패키지로 나눈 모듈형 모놀리스이고, 도메인 경계는 ArchUnit 테스트로 지킵니다.

## 4. 핵심 기술 계약 (스펙)

- 입력: `eunhyeon/` 폴더에서 `./gradlew build` 실행
- 출력: 종료 코드 0. `ticketing-core` 컴파일, 린트(Spotless, Checkstyle, Error Prone), 테스트(컨텍스트 로딩 1개, 경계 규칙 3개), bootJar 생성
- 실패 계약: 포맷 위반, Checkstyle 규칙 위반(`main`), 도메인 경계 위반이 있으면 빌드가 실패합니다. Error Prone 경고는 빌드를 막지 않습니다(결정 B).
- 버전 계약(모두 `gradle/libs.versions.toml`에만 적음, 2026-12-17 Maven Central·Gradle 플러그인 포털 기준 최신 확인)
  - Gradle 래퍼 `8.14.4`, Java 툴체인 21
  - Spring Boot `3.5.16`, `io.spring.dependency-management` `1.1.7`
  - Spotless `8.12.0`, Palantir Java Format `2.103.0`, Checkstyle `14.5.0`, Error Prone 플러그인 `5.2.0`, Error Prone `2.54.0`
  - ArchUnit `1.5.1`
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
  ticketing-core/build.gradle.kts     # Spring Boot 플러그인과 의존성만
  ticketing-core/src/main/java/com/tiggle/core/
    TicketingCoreApplication.java
    {auth,organizer,reservation,payment,coupon,audit}/api/*Api.java   # 빈 공개 인터페이스
  ticketing-core/src/test/java/com/tiggle/core/
    TicketingCoreApplicationTests.java
    architecture/DomainBoundaryArchTest.java
  docs/adr/ADR-001-domain-boundary.md # 도메인 경계 규칙 결정 기록
  docs/handoff/m0-handoff.md          # 이 문서
```

### 설계 결정과 이유

- 저장소(`mavenCentral()`)는 `settings.gradle.kts`에 한 번만 선언하고 `FAIL_ON_PROJECT_REPOS`로 모듈별 선언을 막습니다.
- 모듈 공통 설정은 루트 `subprojects {}`에 둡니다. `build-logic` convention plugin은 미리 컴파일한 플러그인 안에서 버전 카탈로그를 바로 쓸 수 없어 우회 코드가 필요하므로, 모듈이 3개 이상이 되면 다시 검토합니다.
- 루트 `plugins {}`의 플러그인은 `apply false`로 선언해 모듈이 늘어도 클래스로더를 하나로 유지합니다.
- 린트 도구는 맡는 영역을 겹치지 않게 나눕니다. Spotless는 포맷 전부(`main`, `test`), Checkstyle은 포맷터가 못 잡는 코드 모양(`main`만, 테스트 메서드 이름의 밑줄 허용), Error Prone은 버그 패턴(`main`, `test`)입니다.
- 의존성은 지금 쓰는 것만 둡니다(`spring-boot-starter`, 테스트 스택, ArchUnit). 웹은 개인 작업 3에서 추가합니다.
- `eunhyeon/.gitattributes`로 `gradlew.bat`을 CRLF로 둡니다. 루트 `.gitattributes`가 `* text=auto eol=lf`라 배치 파일도 LF가 되는데, 배치 파일은 LF일 때 `goto` 라벨을 못 찾는 경우가 있습니다.
- `gradlew`는 git 인덱스에 100755로 넣습니다. 644면 CI(리눅스)에서 `Permission denied`가 납니다.
- `.gitignore`는 만들지 않습니다. 루트 `.gitignore`가 `.gradle/`, `build/`를 무시하고 `gradle-wrapper.jar`를 예외로 둡니다.

## 5. 작업 단위와 현재 상태

- 계획 승인 상태: 단위 1 승인(2026-12-17). 단위 2·3 승인(2026-12-17, Error Prone은 선택지 B). 단위 4·5 승인(2026-12-17, 공개 창구와 순환 금지)
- 갱신 이력
  - 2026-12-17: 단위 2(공통 빌드 설정을 루트로), 단위 3(린트 도구)을 추가했습니다. 도메인 코드가 생기기 전에 린트를 붙이기 위해 개인 작업 2보다 앞에 둡니다.
  - 2026-12-17: 단위 4(도메인 패키지와 경계 규칙), 단위 5(경계 규칙 ADR)를 추가했습니다.
  - 2026-12-17: 리뷰 지적을 받아 1·2·4절을 현재 상태로 고치고, 완료 단위를 압축했습니다(문서만 변경).
- 사용자 확인
  - 구현 전에 스펙(이 문서 4~5절)을 먼저 쓰고 승인받습니다.
  - 단위 하나를 구현하면 커밋 전에 diff를 보여 주고, 리뷰 후 허락받아 커밋합니다.
  - push와 PR은 내용을 먼저 보여 준 뒤에 합니다.

### 단위 1. Gradle 멀티모듈 골격 — done `e07a543`

- 변경: `.gitattributes`, 래퍼(`gradlew`, `gradlew.bat`, `gradle/wrapper/*`), `gradle/libs.versions.toml`, `settings.gradle.kts`, `ticketing-core/build.gradle.kts`, `TicketingCoreApplication.java`, `TicketingCoreApplicationTests.java`
- 핵심 결정: 래퍼는 로컬 캐시의 Gradle 8.14.4로 생성. 저장소를 `settings.gradle.kts`에서 `FAIL_ON_PROJECT_REPOS`로 강제. 테스트는 `@SpringBootTest` 컨텍스트 로딩 1개
- 한계: 웹 서버, DB 없음

### 단위 2. 공통 빌드 설정을 루트로 옮기기 — done `fb5a02d`

- 변경: `build.gradle.kts`(새로 만듦), `ticketing-core/build.gradle.kts`
- 핵심 결정: `apply false` + `subprojects {}`. `subprojects` 안에서는 `java {}` 단축 문법을 쓸 수 없어 `extensions.configure<JavaPluginExtension>`을 사용
- 근거: 동작을 바꾸지 않는 리팩터링. 전후 `runtimeClasspath`·`testRuntimeClasspath` 의존성 출력이 같음을 `diff`로 확인

### 단위 3. 린트 도구(Spotless, Checkstyle, Error Prone) — done `c9cd9df`

- 변경: `gradle/libs.versions.toml`, `build.gradle.kts`, `config/checkstyle/checkstyle.xml`(새로 만듦)
- 핵심 결정
  - Error Prone 경고를 빌드 실패로 보지 않음(사용자 결정 B, `-Werror` 미사용). 선택지 A(`main`에 `-Werror`)는 Error Prone 버전을 올릴 때마다 새 검사로 빌드가 깨질 수 있는 비용이 있어 택하지 않음
  - Checkstyle 규칙 10개: `AvoidStarImport`, 이름 규칙 7개, `NeedBraces`, `EmptyCatchBlock`. 포맷 규칙은 넣지 않음. `IllegalCatch`는 Spring 전역 예외 처리 때문에 넣지 않음
  - Spotless에 `removeUnusedImports()`를 넣지 않음. Palantir Java Format이 미사용 import를 직접 잡고, 넣으면 google-java-format 의존성이 추가됨
- 검증: 위반 코드를 넣어 확인한 뒤 지움. 포맷 위반·미사용 import → `spotlessJavaCheck FAILED`, `*` import·`main`의 밑줄 메서드 이름 → `checkstyleMain FAILED`, `"a".equals(Integer)` → 경고만 나오고 빌드 성공(`main`, `test` 모두), 테스트 메서드 밑줄 이름 → 통과
- 보류: Error Prone `disableWarningsInGeneratedCode`는 어노테이션 프로세서(예: QueryDSL)를 들일 때 추가. Checkstyle `SuppressWarningsFilter`는 첫 예외가 필요할 때 추가

### 단위 4. 도메인 패키지와 경계 규칙 — done `d346503`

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

### 단위 5. 경계 규칙 ADR — done `ee10a50`

- 구현 결과: [ADR-001](../adr/ADR-001-domain-boundary.md)을 템플릿 형식으로 썼습니다. 리뷰 제안을 받아 "운영 원칙"에 두 가지를 넣었습니다. `api`에는 인터페이스·DTO·예외만 두고 구현은 도메인 내부에 둔다는 것, `common`·`config` 같은 최상위 패키지도 규칙 1에서 도메인 밖이라는 것입니다. 내부 하위 패키지 이름은 M1에서 정하므로 적지 않았습니다.
- 검증(2026-12-17, 스크립트): 규칙 문장이 테스트 주석과 같음, 테스트 이름 3개·도메인 6개·검사 범위(`main`만)·슬라이스 패턴이 테스트와 일치, 링크 3개가 실제 파일을 가리킴, 템플릿 절 5개 모두 있음

- 목표 동작: 단위 4에서 고른 경계 규칙과 그 이유, 감수한 단점이 `docs/adr/ADR-001-domain-boundary.md`에 남는다.
- 근거: m0.md 개인 작업 2가 "규칙과 그렇게 정한 이유는 PR 설명이나 ADR에 기록"을 요구합니다. PR 설명은 머지 후 찾기 어려워 ADR로 남깁니다.
- 변경 파일: `eunhyeon/docs/adr/ADR-001-domain-boundary.md`(새로 만듦, [docs/templates/adr.md](../../../docs/templates/adr.md) 형식)
- 결정 의존: 단위 4의 결정 2개(완료)
- 나눈 근거: 문서만 바꾸는 변경은 동작 변경과 섞지 않습니다.
- 검증 항목: ADR의 규칙 문장과 단위 4 테스트의 규칙 1~3이 일치하는지 대조, 링크가 실제 파일을 가리키는지 확인

## 6. 검증 상태

2026-12-17, HEAD `d346503`, 로컬(Windows, JDK 21.0.10, Git Bash) 기준입니다. 단위별 위반 주입 검증은 5절에 있습니다.

- 통과: `cd eunhyeon && ./gradlew clean build --no-daemon` → `BUILD SUCCESSFUL`, 종료 코드 0. `checkstyleMain`, `spotlessCheck` 실행, `checkstyleTest` SKIPPED
- 통과: 테스트 결과 XML `TicketingCoreApplicationTests` tests=1, `DomainBoundaryArchTest` tests=3, 모두 failures=0, errors=0, skipped=0
- 통과(단위 1 시점): Spring Boot 해석 버전 3.5.16, 클래스 major version 65(Java 21), `gradlew` 100755, `gradlew.bat` CRLF, 커밋 내용만 빈 폴더에 꺼내 빌드 성공
- 미실행: 리눅스 CI 빌드(개인 작업 5에서 확인)

## 7. 남은 위험과 다음 작업

- 위험: Error Prone 경고는 빌드를 막지 않습니다(결정 B). 경고가 생기면 빌드 로그에서 직접 봐야 합니다.
- 위험: 좌석 상태를 `organizer`가 소유하는 구조(단위 4의 제약)가 M1-2 설계와 맞지 않으면 경계 규칙을 다시 봐야 합니다.
- 다음 작업: [m0.md](../../../docs/milestones/m0.md) 개인 작업 3(springdoc-openapi 연결)

## 8. 바로 다음 채팅 작업 (pending)

- 단위 5 diff 리뷰와 커밋, 그다음 개인 작업 3(springdoc-openapi 연결) 스펙 작성
