# Java 린트·포매터 도입 및 활용 가이드

이 문서는 Tiggle 백엔드 팀원이 **Spotless + Checkstyle + ErrorProne** 3종 조합을 5분 안에 본인 프로젝트나 모듈에 그대로 복사해 적용하고, 일상 개발과 규칙 커스터마이징까지 바로 활용할 수 있도록 정리한 실무 가이드입니다.

> 검증 기준 환경: Java 21 (`Temurin-21`), Gradle `8.14.3` (Kotlin DSL), Spring Boot `3.5.16`

## 1. 도구 구성과 역할 분담

세 도구는 서로 겹치지 않도록 역할을 명확히 나누어 구성했습니다.

- **Spotless (`palantirJavaFormat`, `main` + `test`)**: 4칸 들여쓰기, 줄바꿈, 공백, import 정렬, 미사용 import 제거, 파일 끝 개행 등 **기계적인 포맷팅**을 전담합니다.
- **Checkstyle (`maxWarnings = 0`, `main` 전용)**: 와일드카드(`*`) import 금지, 명명 규칙, 빈 블록, 불필요한 제어자, 메서드 길이·매개변수 개수·순환 복잡도 상한 등 **포매터가 잡지 못하는 구조·스타일 규칙**만 검사합니다.
- **ErrorProne (기본 규칙, `main` 전용)**: `javac` 컴파일러 플러그인으로 동작하며, 잘못된 포맷 문자열(`[FormatString]`), 호환되지 않는 타입 간 `equals` 비교(`[EqualsIncompatibleType]`) 같은 **컴파일 타임 버그 패턴**을 탐지합니다.

### 왜 이렇게 나누었나요?

- **포매터와 린터의 충돌 방지**: Checkstyle에 들여쓰기·줄 길이 규칙까지 넣으면 Spotless와 기준이 어긋나 끊임없이 충돌합니다. 포맷은 Spotless에 전담시키고 Checkstyle은 구조 규칙만 맡겼습니다.
- **`main`과 `test`의 적용 범위 분리**: Spotless는 전체 소스(`main` + `test`)에 적용해 코드 스타일을 통일하되, Checkstyle과 ErrorProne은 `main`에만 적용했습니다. 덕분에 한글 테스트 메서드명이나 긴 통합 테스트를 작성할 때 불필요한 마찰이 생기지 않습니다.

## 2. 복사 가능한 기준 설정 파일 경로

이 저장소에서 실제 빌드로 검증을 마친 원본 파일입니다.

- 버전 카탈로그: [gradle/libs.versions.toml](../../gradle/libs.versions.toml)
- Checkstyle 규칙 파일: [config/checkstyle/checkstyle.xml](../../config/checkstyle/checkstyle.xml)
- 루트 Gradle 빌드 스크립트: [build.gradle.kts](../../build.gradle.kts)

### 검증된 호환 버전 목록 (Gradle `8.14.3` + Java 21)

- Spotless Gradle Plugin (`com.diffplug.spotless`): `8.12.0`
- Palantir Java Format: `2.102.0`
- Checkstyle (`toolVersion`): `10.24.0`
- ErrorProne Gradle Plugin (`net.ltgt.errorprone`): `5.2.0`
- ErrorProne Core (`com.google.errorprone:error_prone_core`): `2.43.0`

## 3. 3단계 도입 절차

### 1단계: `gradle/libs.versions.toml`에 버전과 플러그인 추가

```toml
[versions]
spotless = "8.12.0"
palantir-java-format = "2.102.0"
checkstyle = "10.24.0"
errorprone-plugin = "5.2.0"
errorprone = "2.43.0"

[plugins]
spotless = { id = "com.diffplug.spotless", version.ref = "spotless" }
errorprone = { id = "net.ltgt.errorprone", version.ref = "errorprone-plugin" }

[libraries]
errorprone-core = { module = "com.google.errorprone:error_prone_core", version.ref = "errorprone" }
```

### 2단계: `config/checkstyle/checkstyle.xml` 복사

이 저장소의 [config/checkstyle/checkstyle.xml](../../config/checkstyle/checkstyle.xml) 파일을 대상 프로젝트의 동일한 경로(`config/checkstyle/checkstyle.xml`)로 복사합니다.

### 3단계: 루트 `build.gradle.kts`에 공통 설정 적용

멀티모듈 프로젝트 기준 설정입니다.

```kotlin
import com.diffplug.gradle.spotless.SpotlessExtension
import net.ltgt.gradle.errorprone.errorprone
import org.gradle.api.plugins.quality.CheckstyleExtension

plugins {
    alias(libs.plugins.spotless) apply false
    alias(libs.plugins.errorprone) apply false
}

val palantirJavaFormatVersion = libs.versions.palantir.java.format.get()
val checkstyleVersion = libs.versions.checkstyle.get()
val errorproneCore = libs.errorprone.core

subprojects {
    apply(plugin = "java")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "checkstyle")
    apply(plugin = "net.ltgt.errorprone")

    extensions.configure<SpotlessExtension> {
        java {
            target("src/**/*.java")
            palantirJavaFormat(palantirJavaFormatVersion)
            removeUnusedImports()
            trimTrailingWhitespace()
            endWithNewline()
        }
    }

    extensions.configure<CheckstyleExtension> {
        toolVersion = checkstyleVersion
        configFile = rootProject.file("config/checkstyle/checkstyle.xml")
        maxWarnings = 0
        isIgnoreFailures = false
    }

    dependencies {
        add("errorprone", errorproneCore)
    }

    tasks.named<JavaCompile>("compileJava") {
        options.errorprone.enabled.set(true)
    }

    tasks.named<JavaCompile>("compileTestJava") {
        options.errorprone.enabled.set(false)
    }

    tasks.named("checkstyleTest") {
        enabled = false
    }
}
```

- **단일 모듈 프로젝트인 경우**: `plugins { ... }`에서 `apply false`를 제거하고, `checkstyle`을 함께 선언한 뒤 `subprojects { ... }` 껍질 없이 최상위에 그대로 배치하면 됩니다.
- **첫 적용 확인**: 설정을 마친 뒤 아래 명령으로 기존 코드를 자동 정렬하고 전체 검사를 통과시켜 보세요.

```bash
./gradlew spotlessApply check --no-daemon
```

## 4. 일상 개발 명령어

- **코드 자동 포맷팅**: 코드를 수정한 뒤 커밋 전에 실행합니다.
  ```bash
  ./gradlew spotlessApply
  ```
- **전체 품질 검사 (포맷 + 컴파일·ErrorProne + Checkstyle + 테스트)**: PR 전 필수 실행 명령입니다.
  ```bash
  ./gradlew check
  ```
- **개별 검사만 빠르게 실행하기**:
  - 포맷 위반만 확인: `./gradlew spotlessCheck`
  - Checkstyle만 확인: `./gradlew checkstyleMain`
  - 컴파일 및 ErrorProne만 확인: `./gradlew compileJava`
- **위반 발생 시 확인 경로**:
  - Spotless 위반은 콘솔에 정확한 diff를 출력하며, `./gradlew spotlessApply`로 즉시 자동 수정됩니다.
  - Checkstyle 위반은 콘솔 메시지와 `{모듈}/build/reports/checkstyle/main.html` 리포트에서 원인과 줄 번호를 확인할 수 있습니다.
  - ErrorProne 위반은 컴파일 출력에 `[BugPatternName]`과 공식 설명 URL이 함께 출력됩니다.

## 5. 규칙 커스터마이징 방법

### Checkstyle 임계값 조정 및 규칙 편집

[config/checkstyle/checkstyle.xml](../../config/checkstyle/checkstyle.xml)에서 팀 합의에 따라 숫자를 바로 바꿀 수 있습니다.

- **메서드 최대 길이 변경** (현재 80줄, 빈 줄 제외):
  ```xml
  <module name="MethodLength">
      <property name="max" value="100"/>
      <property name="countEmpty" value="false"/>
  </module>
  ```
- **매개변수 개수·순환 복잡도 상한 변경** (현재 7개, 12): `ParameterNumber`와 `CyclomaticComplexity`의 `max` 값을 조정합니다.
- **국소 예외 억제**: 불가피한 한 메서드나 클래스만 예외 처리할 때는 `SuppressWarningsFilter`가 이미 켜져 있으므로 아래처럼 대상 규칙 이름을 명시합니다.
  ```java
  @SuppressWarnings("checkstyle:ParameterNumber")
  public void createOrder(/* ... */) {
      // ...
  }
  ```

### ErrorProne 규칙 강도 조정 및 국소 억제

특정 버그 패턴을 경고(`WARN`)에서 컴파일 에러(`ERROR`)로 승격하거나 끌 때는 `compileJava` 블록에 `check(...)`를 추가합니다.

```kotlin
import net.ltgt.gradle.errorprone.CheckSeverity

tasks.named<JavaCompile>("compileJava") {
    options.errorprone.enabled.set(true)
    options.errorprone.check("EqualsIncompatibleType", CheckSeverity.ERROR)
    options.errorprone.check("MissingSummary", CheckSeverity.OFF)
}
```

코드 한 곳에서만 억제해야 한다면 표준 `@SuppressWarnings`에 패턴 이름을 적습니다.

```java
@SuppressWarnings("EqualsIncompatibleType")
```

### IntelliJ IDEA 연동 팁

- **Checkstyle 실시간 확인**: `Checkstyle-IDEA` 플러그인을 설치한 뒤 `Settings > Tools > Checkstyle`에서 `Configuration File`에 `config/checkstyle/checkstyle.xml`을 등록하면 에디터에서 바로 경고를 볼 수 있습니다.
- **포맷팅 일관성 유지**: IntelliJ 기본 포매터(`Cmd + Option + L`)는 Palantir Java Format과 미세하게 다를 수 있습니다. `palantir-java-format` IntelliJ 플러그인을 설치하거나, 커밋 전 `./gradlew spotlessApply` 실행을 습관화하는 편이 가장 안전합니다.

## 6. 주의 사항 및 환경 함정

- **ErrorProne `5.2.0` Kotlin DSL 프로퍼티 이름**: 이전 버전 블로그 예제에 자주 나오는 `options.errorprone.isEnabled.set(true)`는 `net.ltgt.errorprone` `5.2.0`에서 컴파일되지 않습니다. 반드시 `options.errorprone.enabled.set(true)`를 사용하세요.
- **ErrorProne `2.43.0` 최소 JDK 요구사항**: `error_prone_core` `2.43.0` 이상은 실행 시 JDK 21 이상을 요구합니다. 프로젝트 Gradle Toolchain을 Java 21로 맞춰 두어야 합니다.
- **Checkstyle에 포맷 규칙 추가 금지**: `Indentation`, `LineLength`, `WhitespaceAround` 등을 `checkstyle.xml`에 다시 넣으면 Spotless와 충돌하므로 추가하지 않습니다.
