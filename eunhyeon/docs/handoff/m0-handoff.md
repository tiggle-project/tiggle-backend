# M0 기반 준비 핸드오프 (은현)

> GitHub Issue가 아직 없어 `issue-{번호}-handoff.md` 대신 이 이름을 씁니다. 이슈가 생기면 `issue-{번호}-handoff.md`로 이름을 바꾸고 링크를 고칩니다.

## 0. 참조 문서

- [docs/harness/README.md](../../../docs/harness/README.md): Tiggle 적용 사항(경로, 핸드오프 추적). 이 문서 작성 시점에 읽고 적용.
- [handoff_convention.md](../../../docs/harness/personal_convention/handoff_convention.md): 이 문서의 구조, 작업 단위 설계, 계획 승인 절차. 읽고 적용.
- [work_scope_convention.md](../../../docs/harness/personal_convention/work_scope_convention.md): 한 채팅 한 단위, `git diff --check`, 보고 형식. 읽고 적용.
- [docs/milestones/m0.md](../../../docs/milestones/m0.md): 개인 작업 1~6의 목표와 확인 방법. 읽음.
- 없는 참조: `AGENTS.md`, `testing_convention.md`, `comment-style.md`(harness README "아직 없는 참조 대상"대로 건너뜀).
- 참고만 한 구성: `siyeong/`, `yuseong/`(머지됨). 복사하지 않음.

## 1. 이슈와 브랜치

- Issue: 없음(2026-12-17 `gh issue list` 결과 0건, 실제 확인)
- 브랜치: `feat/eunhyeon-m0`, 작업 위치 `C:\tiggle`
- 시작 HEAD: `69bebee`, 작업 트리 깨끗함

## 2. 목표와 범위

- 이번 범위: M0 개인 작업 1번 "Gradle 멀티모듈 골격"만.
- 제외: 개인 작업 2~6(도메인 패키지·ArchUnit, springdoc, Docker Compose, GitHub Actions, 스파이크), 린트 도구(Spotless, Checkstyle, Error Prone), 루트 공용 영역과 다른 팀원 폴더 수정, `docs/progress.md` 갱신(공용 파일이라 PR 단계에서 따로 확인).

## 3. 프로젝트 맥락

Tiggle은 이후 `mock-pg`(M3), `notification-service`(M7), `settlement-batch`(M10) 같은 모듈이 늘어납니다. 지금은 `ticketing-core` 하나만 두되, 모듈을 추가할 틀(`settings.gradle.kts`의 `include`)과 버전을 한 곳에서 관리하는 틀(`gradle/libs.versions.toml`)을 먼저 만듭니다.

## 4. 핵심 기술 계약 (스펙)

- 입력: `eunhyeon/` 폴더에서 `./gradlew build` 실행
- 출력: 종료 코드 0, `ticketing-core` 컴파일·테스트·bootJar 생성
- 버전 계약
  - Spring Boot `3.5.16`(Maven Central 기준 3.5.x 최신, 2026-12-17 확인)
  - `io.spring.dependency-management` `1.1.7`
  - Java 툴체인 21
  - Gradle 래퍼 `8.14.4`(로컬 캐시에 있는 8.x 최신 패치. Spring Boot 3.5는 Gradle 8.x를 공식 지원)
- 버전은 `gradle/libs.versions.toml`에만 적고, `ticketing-core/build.gradle.kts`에는 버전 문자열을 쓰지 않습니다.
- 패키지: `com.tiggle.core`
- 비밀값: 없음

### 파일 구성(예정)

```
eunhyeon/
  .gitattributes                      # *.bat CRLF, gradlew LF
  gradlew, gradlew.bat
  gradle/wrapper/gradle-wrapper.jar, gradle-wrapper.properties
  gradle/libs.versions.toml
  settings.gradle.kts                 # rootProject.name, 저장소, include("ticketing-core")
  ticketing-core/build.gradle.kts
  ticketing-core/src/main/java/com/tiggle/core/TicketingCoreApplication.java
  ticketing-core/src/test/java/com/tiggle/core/TicketingCoreApplicationTests.java
```

### 설계 결정과 이유

- 루트 `build.gradle.kts`를 두지 않습니다. 지금 공통 설정은 툴체인 하나뿐이라 `ticketing-core`에 둡니다. 두 번째 모듈이 생기는 단계에서 공통 설정을 루트나 convention plugin으로 옮깁니다. 대안(지금 `subprojects {}` 블록)은 쓰지 않는 설정을 미리 만드는 것이라 뺐습니다.
- 저장소(`mavenCentral()`)는 `settings.gradle.kts`의 `dependencyResolutionManagement`에 한 번만 선언합니다. 모듈마다 `repositories {}`를 반복하지 않게 하기 위해서입니다.
- 의존성은 `spring-boot-starter`(웹 없음)와 테스트용 `spring-boot-starter-test`, `junit-platform-launcher`만 둡니다. 웹은 개인 작업 3(springdoc)에서 추가합니다. 카탈로그에도 지금 쓰는 항목만 둡니다.
- 테스트는 `@SpringBootTest` 컨텍스트 로딩 1개입니다. 빈 앱에서 실패할 수 있는 유일한 지점(자동 설정 조립)을 확인합니다.
- `eunhyeon/.gitattributes`를 둡니다. 루트 `.gitattributes`가 `* text=auto eol=lf`라 `gradlew.bat`도 LF로 저장되는데, 배치 파일은 LF일 때 `goto` 라벨을 못 찾는 경우가 있습니다. 루트는 공용 영역이라 내 폴더에만 둡니다.
- `gradlew`는 git 인덱스에 실행 권한(100755)으로 넣습니다. Windows에서 추가하면 644로 들어가 CI(리눅스)에서 `Permission denied`가 납니다.
- `.gitignore`는 만들지 않습니다. 루트 `.gitignore`가 `.gradle/`, `build/`를 이미 무시하고 `gradle-wrapper.jar`를 예외로 둡니다.

## 5. 작업 단위와 현재 상태

- 계획 승인 상태: 단위 1 승인(2026-12-17). 단위 2·3 승인(2026-12-17, Error Prone은 선택지 B). 단위 4·5 승인(2026-12-17, 공개 창구와 순환 금지)
- 갱신 이력: 2026-12-17 단위 2(공통 빌드 설정을 루트로), 단위 3(린트 도구)을 추가했습니다. 2절에서 제외했던 린트를, 도메인 코드가 생기기 전에 붙이기 위해 개인 작업 2보다 앞에 둡니다. m0.md에 없는 항목이며 사용자가 요청했습니다.
- 사용자 확인: 구현 전에 스펙(이 문서 4~5절)을 먼저 쓰고 승인받는다. push와 PR은 내용을 먼저 보여 준 뒤에 한다.

### 단위 1. Gradle 멀티모듈 골격 — done

- 목표 동작: `eunhyeon/`에서 `./gradlew build`를 실행하면 카탈로그 버전으로 `ticketing-core`가 빌드되고 테스트 1개가 통과한다.
- 변경 파일
  - 비문서: `.gitattributes`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `gradle/libs.versions.toml`, `settings.gradle.kts`, `ticketing-core/build.gradle.kts`, `TicketingCoreApplication.java`
  - 테스트: `TicketingCoreApplicationTests.java`
- 테스트: 새로 추가. 앱 클래스가 없으면 `@SpringBootTest`가 설정 클래스를 못 찾아 실패하므로 수정 전 실패에 해당.
- 결정 의존: 없음
- 나눈 근거: 래퍼·카탈로그·모듈·앱은 따로 떼면 빌드가 되지 않는 중간 커밋이 생겨 한 단위로 둡니다. 비문서 파일이 6개를 넘지만 래퍼 4개는 생성물이라 나누지 않습니다.
- 구현 결과: 스펙대로 구현했습니다. 래퍼는 로컬 캐시의 Gradle 8.14.4로 `gradle wrapper --gradle-version 8.14.4`를 실행해 만들었습니다. `settings.gradle.kts`에 `FAIL_ON_PROJECT_REPOS`를 넣어 모듈별 `repositories {}` 선언을 막았습니다. `.gitattributes`에 `*.jar binary`를 함께 넣었습니다.
- 끝난 상태: `./gradlew build`로 컴파일, 컨텍스트 로딩 테스트, bootJar 생성까지 동작합니다. 웹 서버, DB, 도메인 패키지는 아직 없습니다.

### 검증 항목(구현 전에 정함)

1. `cd eunhyeon && ./gradlew build` 종료 코드 0
2. 테스트가 실제로 실행됨: `ticketing-core/build/test-results/test/*.xml`에서 tests=1, failures=0, errors=0, skipped=0
3. Spring Boot 해석 버전이 3.5.16: `./gradlew :ticketing-core:dependencyInsight --dependency spring-boot --configuration runtimeClasspath`
4. Java 21 바이트코드: 컴파일된 클래스 major version 65
5. `ticketing-core/build.gradle.kts`에 버전 문자열(숫자.숫자) 없음
6. git 인덱스에서 `gradlew` 모드 100755, `gradle-wrapper.jar`가 무시되지 않음(`git check-ignore`)
7. 변경이 `eunhyeon/` 안에만 있음(`git status --short`), `git diff --check` 통과

### 단위 2. 공통 빌드 설정을 루트로 옮기기 — done

- 구현 결과: 스펙대로 구현했습니다. `subprojects` 안에서는 `java {}` 단축 문법을 쓸 수 없어 `extensions.configure<JavaPluginExtension>`로 툴체인을 설정했습니다.
- 검증(2026-12-17): `./gradlew build` 종료 코드 0, tests=1·failures=0. 리팩터링 전후 `runtimeClasspath`·`testRuntimeClasspath` 의존성 출력이 같음(`diff`). major version 65. 모듈 파일에 공통 설정 없음.

- 목표 동작: 모든 하위 모듈에 공통인 빌드 설정이 루트 `build.gradle.kts` 한 곳에 있고, `./gradlew build` 결과는 단위 1과 같다.
- 성격: 동작을 바꾸지 않는 리팩터링. 단위 3의 린트 설정을 모든 모듈에 걸 자리를 만듭니다.
- 변경 파일
  - 비문서: `build.gradle.kts`(새로 만듦), `ticketing-core/build.gradle.kts`
  - 테스트: 없음. 단위 1의 컨텍스트 로딩 테스트와 검증 항목이 그대로 통과하는 것을 근거로 삼습니다.
- 설계
  - 루트 `plugins {}`에 Spring Boot, dependency-management 플러그인을 `apply false`로 선언합니다. 모듈마다 플러그인을 따로 불러오면 클래스로더가 갈려 모듈이 늘 때 빌드가 느려지고 충돌할 수 있습니다.
  - `subprojects {}`로 옮기는 것: `java` 플러그인, `group`, Java 21 툴체인, `UTF-8` 인코딩, JUnit Platform. `ticketing-core`에는 Spring Boot 플러그인과 의존성만 남깁니다.
  - 대안(`build-logic` convention plugin)은 쓰지 않습니다. Gradle 권장 방식이지만, 미리 컴파일한 플러그인 안에서는 버전 카탈로그(`libs.`)를 바로 쓸 수 없어 우회 코드가 필요합니다. 모듈이 하나뿐인 지금은 이점보다 비용이 큽니다. 모듈이 3개 이상이 되면 다시 검토합니다.
- 결정 의존: 없음
- 나눈 근거: 리팩터링과 동작 변경(단위 3)을 섞지 않습니다.
- 검증 항목
  1. `./gradlew build` 종료 코드 0, 테스트 결과 tests=1, failures=0
  2. 리팩터링 전후 `./gradlew :ticketing-core:dependencies --configuration runtimeClasspath` 출력이 같음
  3. 클래스 major version 65 유지
  4. `ticketing-core/build.gradle.kts`에 툴체인, 인코딩, `useJUnitPlatform` 설정이 남아 있지 않음

### 단위 3. 린트 도구(Spotless, Checkstyle, Error Prone) — done

- 구현 결과: 스펙대로 구현했습니다. Error Prone은 선택지 B(`-Werror` 없음)입니다. Spotless의 `removeUnusedImports()`는 넣지 않았습니다. Palantir Java Format이 미사용 import를 직접 잡는 것을 검증 2b로 확인했고, 넣으면 google-java-format 의존성이 하나 더 붙기 때문입니다.
- 검증(2026-12-17, 위반 코드는 넣고 확인한 뒤 바로 지움)
  1. 통과: 현재 코드로 `./gradlew build` 종료 코드 0. `spotlessCheck`, `checkstyleMain` 실행, `checkstyleTest` SKIPPED
  2. 통과: 들여쓰기 2칸 파일 → `spotlessJavaCheck FAILED`
  - 2b. 통과: 미사용 import → `spotlessJavaCheck FAILED`
  3. 통과: `import java.util.*;` → `checkstyleMain FAILED`
  4. 통과(B 기준): `main`의 `"a".equals(Integer)` → `warning: [EqualsIncompatibleType]`, 빌드 성공. `test`에 넣어도 같은 경고가 나와 Error Prone이 테스트 코드에도 걸리는 것을 확인
  5. 통과: 테스트 메서드 `context_loads` → 빌드 성공. 같은 이름 규칙 위반을 `main`에 넣으면 `checkstyleMain FAILED`
  6. 통과: 임시 파일을 지운 뒤 작업 트리에 이번 단위 변경만 남고 `./gradlew build` 성공
  7. 통과: 변경은 `eunhyeon/` 안에만 있음, `git diff --cached --check` 통과
  - 추가: 스테이징한 내용만 빈 폴더에 꺼내 `./gradlew build` 성공(`config/` 누락 없음)

- 목표 동작: 포맷이 어긋나거나, 금지한 코드 모양이 있거나, 버그 패턴이 있는 코드는 `./gradlew build`에서 실패한다.
- 변경 파일
  - 비문서: `gradle/libs.versions.toml`, `build.gradle.kts`, `config/checkstyle/checkstyle.xml`(새로 만듦)
  - 테스트: 없음. 대신 위반 코드를 일부러 넣어 실패하는지 보는 검증을 합니다(아래 검증 항목 2~4).
- 버전(2026-12-17 Maven Central과 Gradle 플러그인 포털에서 최신 확인, 스크래치 프로젝트에서 Gradle 8.14.4·JDK 21로 동작 확인)
  - Spotless 플러그인 `8.12.0`, Palantir Java Format `2.103.0`
  - Checkstyle `14.5.0`
  - Error Prone Gradle 플러그인 `5.2.0`, Error Prone `2.54.0`
- 도구마다 맡는 영역을 겹치지 않게 나눕니다. 같은 문제를 두 도구가 잡으면 규칙을 바꿀 때 두 곳을 고쳐야 하고, 오류 메시지도 두 번 나옵니다.
  - Spotless(Palantir Java Format): 들여쓰기, 줄바꿈, 줄 길이, 공백, import 정렬, 미사용 import 제거, 파일 끝 개행. `main`과 `test` 모두. 고칠 때는 `./gradlew spotlessApply`.
  - Checkstyle: 포맷터가 못 잡는 코드 모양만 봅니다. `main`에만 적용합니다(테스트 메서드 이름에 밑줄을 쓸 수 있게).
    - `AvoidStarImport`: `*` import 금지
    - 이름 규칙: `PackageName`, `TypeName`, `MethodName`, `MemberName`, `ParameterName`, `LocalVariableName`, `ConstantName`
    - `NeedBraces`: `if`, `for` 본문에 중괄호 강제
    - `EmptyCatchBlock`: 예외를 조용히 삼키는 빈 `catch` 금지
    - `IllegalCatch`는 넣지 않습니다. Spring 전역 예외 처리에서 `Exception`을 잡아야 할 때가 있습니다.
    - 공백·들여쓰기·줄 길이 규칙은 넣지 않습니다(Spotless 담당).
  - Error Prone: 컴파일할 때 버그 패턴을 검사합니다. `main`, `test` 모두 적용합니다.
- 결정 필요(1개): Error Prone 경고를 빌드 실패로 볼지
  - 스크래치 확인 결과, Error Prone 기본 설정에서는 `String.equals(Integer)` 같은 명백한 버그도 경고로만 나오고 빌드가 통과합니다.
  - 선택지 A(추천): `main` 컴파일에 `-Werror`를 걸어 경고도 실패로 봅니다. `test`는 경고만 냅니다. 코드가 거의 없는 지금 걸어야 고칠 양이 적고, 꼭 필요한 예외는 `@SuppressWarnings("규칙이름")`과 이유 주석으로 남깁니다.
  - 선택지 B: 기본값 그대로 둡니다(ERROR 등급만 실패). 경고는 빌드 로그에만 남습니다.
  - A의 위험: `-Werror`는 javac 자체 경고에도 걸립니다. 지금은 `-Xlint`를 켜지 않아 javac 경고가 거의 없지만, 사용 중단(deprecated) API를 쓰면 실패할 수 있습니다. 그럴 때는 해당 줄만 억제하고 이유를 적습니다.
  - A의 추가 비용: Error Prone 버전을 올리면 새 검사가 생겨 빌드가 깨질 수 있습니다. 버전을 올릴 때 경고를 정리하는 작업이 함께 따라옵니다.
  - 사용자 결정(2026-12-17): B. 기본값을 유지하고 `-Werror`를 걸지 않습니다.
- 결정 의존: 위 결정 1개(Error Prone 경고 처리). 결정 완료. Spotless와 Checkstyle은 결정과 무관합니다.
- 나눈 근거: 세 도구는 모두 "검사에 걸리면 빌드가 실패한다"는 같은 동작을 만들고, 같은 파일(`build.gradle.kts`, 카탈로그)을 고치므로 한 단위로 둡니다.
- 검증 항목
  1. 현재 코드로 `./gradlew build` 종료 코드 0, 태스크 목록에 `spotlessCheck`, `checkstyleMain`이 실행됨
  2. 포맷 위반(들여쓰기 2칸) 파일을 임시로 넣으면 `spotlessCheck`가 실패
  3. `import java.util.*;`를 넣으면 `checkstyleMain`이 실패
  4. `"a".equals(1)`을 넣으면 `compileJava`가 실패(선택지 A일 때). B면 경고가 나오고 빌드가 통과하는지 확인
  5. 테스트 메서드 이름에 밑줄(`context_loads`)을 써도 통과(Checkstyle이 `test`에 안 걸림)
  6. 2~5의 임시 코드를 지운 뒤 `git status --short`가 깨끗하고 `./gradlew build`가 다시 통과
  7. 변경이 `eunhyeon/` 안에만 있고 `git diff --check` 통과

### 단위 4. 도메인 패키지와 경계 규칙 — done(커밋 전 리뷰 대기)

- 사용자 결정(2026-12-17): 결정 1은 선택지 A(공개 창구), 결정 2는 순환 참조 금지를 넣음.
- 구현 결과: 스펙대로 구현했습니다. 도메인별 규칙 6개를 `CompositeArchRule`로 묶어 규칙 1·2를 각각 테스트 하나로 만들었습니다. 규칙 문장은 테스트 클래스 위 주석에 그대로 적었습니다.
- 검증(2026-12-17, 위반 코드는 넣고 확인한 뒤 바로 지움)
  1. 통과: `./gradlew build` 종료 코드 0. `DomainBoundaryArchTest` tests=3, failures=0(`outsideClassesUseOnlyDomainApi`, `apiDoesNotExposeDomainInternals`, `domainsAreFreeOfCycles`)
  2. 통과: `auth` → `reservation` 내부 클래스 → 규칙 1만 실패
  3. 통과: 루트 패키지 → `auth` 내부 클래스 → 규칙 1만 실패
  4. 통과: `ReservationApi`가 내부 클래스를 반환 → 규칙 2만 실패
  5. 통과: `reservation` → `organizer.api`, `organizer` → `reservation.api` → 규칙 3만 실패
  6. 통과: `auth` → `reservation.api`만 참조 → 세 규칙 모두 통과
  7. 통과: 임시 파일을 지운 뒤 이번 단위 파일만 남고 `./gradlew build` 성공
  8. 통과: 변경은 `eunhyeon/` 안에만 있음, `git diff --check` 통과

- 목표 동작: 한 도메인이 다른 도메인의 공개 창구(`api` 패키지) 밖 클래스를 참조하면 `./gradlew build`의 ArchUnit 테스트가 실패한다.
- 근거(m0.md 개인 작업 2): 도메인끼리 엔티티나 리포지토리를 가져다 쓰면 한 도메인을 고칠 때 다른 도메인이 깨지고, M7처럼 일부를 별도 서버로 떼어 내기 어려워집니다.
- M3(이벤트) 전에 도메인끼리 직접 불러야 하는 곳(m1.md, feature-spec.md 기준)
  - `auth` → `reservation`: 탈퇴 시 진행 중 예약 검사(M1-3 작업 5)
  - `reservation` → `organizer`: 좌석 선점 시 회차·좌석 상태 확인과 변경(RSV-01)
  - `organizer` → `auth`: 주최자의 자기 행사 검사(AUTH-07)는 인증 정보만 쓰면 되므로 `auth` 내부를 볼 필요가 없습니다.
- 결정 필요 1: 경계 규칙 방식
  - 선택지 A(추천): 공개 창구 방식. 도메인마다 `api` 패키지를 두고, 다른 도메인은 그 패키지만 참조합니다. 위 직접 호출(탈퇴 검사, 좌석 선점)을 M3 전에 구현할 수 있고, ArchUnit 규칙이 패키지 이름 하나로 정해져 읽기 쉽습니다.
  - 선택지 B: 전면 금지 방식. 도메인끼리 어떤 클래스도 참조하지 않습니다. 가장 엄격하지만, 이벤트가 생기는 M3 전에는 탈퇴 검사와 좌석 선점을 구현할 수 없습니다.
  - 선택지 C: 최상위 패키지 공개 방식(Spring Modulith 기본). 도메인 최상위 패키지의 클래스는 공개, 하위 패키지는 내부로 봅니다. 공개 대상이 "최상위에 둔 것"이라 파일을 어디 두느냐로 공개 여부가 바뀌고, 실수로 최상위에 둔 클래스가 그대로 공개됩니다.
- 결정 필요 2: 도메인 사이 순환 참조 금지를 넣을지
  - 추천: 넣습니다. A→B, B→A가 모두 생기면 둘을 떼어 낼 수 없어 경계 규칙의 목적(M7 분리)이 무너집니다.
  - 이 규칙의 결과: `reservation` → `organizer`(좌석 선점)가 있으므로 `organizer`는 `reservation`을 부를 수 없습니다. ORG-02 "회차별 판매 현황"은 `organizer`가 가진 좌석 상태(`SOLD` 수)로 계산해야 합니다. 즉 좌석 상태는 `organizer`가 소유하고 `reservation`이 공개 창구로 바꾸는 구조가 됩니다. 이 구조는 M1-2에서 확정합니다.
- 규칙(선택지 A와 순환 금지 기준, 한 문장): "도메인 밖의 클래스는 그 도메인의 `api` 패키지만 참조하고, `api` 패키지는 자기 도메인 내부를 드러내지 않으며, 도메인 사이에 순환 참조가 없다."
  1. 도메인 `D` 밖의 모든 클래스(다른 도메인, 루트 패키지 포함)는 `D`의 `api` 밖 클래스에 의존하지 않는다. 다른 도메인만 막으면 루트 패키지의 설정 클래스가 내부를 직접 쓰는 길이 남습니다.
  2. `D.api`의 클래스는 `D`의 `api` 밖 클래스에 의존하지 않는다. 공개 인터페이스가 엔티티를 반환하면 엔티티가 그대로 다른 도메인에 노출되기 때문입니다. 구현 클래스가 `api` 인터페이스를 구현하는 방향(내부 → `api`)은 허용됩니다.
  3. `com.tiggle.core.(*)` 단위로 순환 참조가 없다.
  - 적용 범위: `main` 코드만 검사합니다(테스트 코드 제외). 테스트는 여러 도메인을 함께 조립할 수 있어야 합니다.
- 패키지 구성(M0 범위)
  - `com.tiggle.core.{auth, organizer, reservation, payment, coupon, audit}` 여섯 도메인. m0.md가 팀 공통으로 맞추라고 한 구분입니다.
  - 도메인마다 `api` 패키지에 빈 인터페이스 하나(`AuthApi`, `OrganizerApi`, `ReservationApi`, `PaymentApi`, `CouponApi`, `AuditApi`)를 둡니다.
  - 도메인 내부 하위 패키지(예: `domain`, `application`, `infrastructure`)는 M1에서 실제 클래스가 생길 때 정합니다. 빈 패키지를 미리 만들지 않습니다.
  - 공용 패키지(`common`)도 아직 만들지 않습니다. 생기면 "`common`은 어떤 도메인에도 의존하지 않는다" 규칙을 같은 테스트에 추가합니다.
- 변경 파일
  - 비문서: `gradle/libs.versions.toml`(ArchUnit `1.5.1`, Maven Central 최신 2026-12-17 확인), `ticketing-core/build.gradle.kts`(테스트 의존성), `api` 인터페이스 6개
  - 테스트: `ticketing-core/src/test/java/com/tiggle/core/architecture/DomainBoundaryArchTest.java`(새로 만듦)
- 테스트: 새로 추가. 위반 코드를 넣으면 실패, 지우면 통과하는 것을 아래 검증 항목 2~6으로 확인합니다.
- 결정 의존: 위 결정 2개
- 나눈 근거: 패키지와 그 패키지를 검사하는 테스트는 나누면 안 되는 경우(동작과 그 테스트)라 한 단위로 둡니다. 비문서 파일이 8개라 크기 신호(6개 이상)에 걸리지만, 그중 6개는 내용이 없는 인터페이스라 나누지 않습니다.
- 검증 항목
  1. `./gradlew build` 종료 코드 0, ArchUnit 테스트 3개(규칙 1~3)가 실행되고 통과(테스트 결과 XML)
  2. `auth`에 `reservation` 내부 클래스를 참조하는 코드를 임시로 넣으면 규칙 1 실패
  3. 루트 패키지(`com.tiggle.core`)에 `auth` 내부 클래스를 참조하는 코드를 넣으면 규칙 1 실패
  4. `reservation.api` 인터페이스가 `reservation` 내부 클래스를 반환하게 하면 규칙 2 실패
  5. `reservation` → `organizer.api`, `organizer` → `reservation.api` 참조를 함께 넣으면 규칙 3 실패
  6. `auth` → `reservation.api` 참조만 넣으면 통과(허용 경로가 막히지 않음)
  7. 임시 코드를 지운 뒤 `git status --short`에 이번 단위 변경만 남고 `./gradlew build` 통과
  8. 변경이 `eunhyeon/` 안에만 있고 `git diff --check` 통과

### 단위 5. 경계 규칙 ADR — pending

- 목표 동작: 단위 4에서 고른 경계 규칙과 그 이유, 감수한 단점이 `docs/adr/ADR-001-domain-boundary.md`에 남는다.
- 근거: m0.md 개인 작업 2가 "규칙과 그렇게 정한 이유는 PR 설명이나 ADR에 기록"을 요구합니다. PR 설명은 머지 후 찾기 어려워 ADR로 남깁니다.
- 변경 파일: `eunhyeon/docs/adr/ADR-001-domain-boundary.md`(새로 만듦, [docs/templates/adr.md](../../../docs/templates/adr.md) 형식)
- 결정 의존: 단위 4의 결정 2개
- 나눈 근거: 문서만 바꾸는 변경은 동작 변경과 섞지 않습니다.
- 검증 항목: ADR의 규칙 문장과 단위 4 테스트의 규칙 1~3이 일치하는지 대조, 링크가 실제 파일을 가리키는지 확인

## 6. 검증 상태

2026-12-17, 로컬(Windows, JDK 21.0.10, Git Bash) 기준입니다.

1. 통과: `cd eunhyeon && ./gradlew build --no-daemon` → `BUILD SUCCESSFUL`, 종료 코드 0
2. 통과: 테스트 결과 XML `tests="1" skipped="0" failures="0" errors="0"`
3. 통과: `dependencyInsight` → `org.springframework.boot:spring-boot:3.5.16`
4. 통과: `TicketingCoreApplication.class` major version 65(Java 21)
5. 통과: `ticketing-core/build.gradle.kts`에 버전 문자열 없음
6. 통과: 인덱스에서 `gradlew` 100755, `gradle-wrapper.jar`는 무시되지 않음, `gradlew` LF / `gradlew.bat` 작업 트리 CRLF
7. 통과: 변경은 `eunhyeon/` 안에만 있음, `git diff --cached --check` 통과
8. 통과(추가): 스테이징한 내용만 `git checkout-index`로 빈 폴더에 꺼내 `./gradlew build` → 종료 코드 0, tests=1
- 미실행: 리눅스 CI 빌드(개인 작업 5에서 확인)

## 7. 남은 위험과 다음 작업

- 위험: Error Prone 경고는 빌드를 막지 않습니다(결정 B). 경고가 생기면 빌드 로그에서 직접 봐야 합니다.
- 다음 작업: [m0.md](../../../docs/milestones/m0.md) 개인 작업 2(도메인 패키지와 경계 규칙)

## 8. 바로 다음 채팅 작업 (pending)

- 단위 4 diff 리뷰와 커밋, 그다음 단위 5(경계 규칙 ADR)
