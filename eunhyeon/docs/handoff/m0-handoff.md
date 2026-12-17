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

- 계획 승인 상태: 승인(2026-12-17, 단위 1)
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

- 다음 작업: [m0.md](../../../docs/milestones/m0.md) 개인 작업 2(도메인 패키지와 경계 규칙)

## 8. 바로 다음 채팅 작업 (pending)

- 개인 작업 2(도메인 패키지와 경계 규칙)의 스펙을 이 문서 5절에 단위로 추가하고 승인받기. 구현은 승인 후.
