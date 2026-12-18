# 용환 코드 스타일

## 기본

- Java 21과 Spring Boot 프로젝트의 기존 포맷을 우선합니다.
- 클래스와 메서드는 한 가지 책임을 갖게 하고, 공개 계약을 클래스 상단과 public 메서드부터 읽히게 배치합니다.
- 사용하지 않는 import와 주석은 남기지 않습니다. IDE 포맷터가 만든 import·줄바꿈 변경은 되돌리지 않습니다.
- 파일 하나의 변경 목적은 하나로 유지하고, 포맷 전용 변경을 기능 변경과 섞지 않습니다.

## 이름과 패키지

- 클래스·인터페이스·enum은 `PascalCase`, 메서드·변수는 `camelCase`, 상수는 `UPPER_SNAKE_CASE`를 사용합니다.
- 패키지는 소문자로 작성합니다.
- 도메인은 `auth`, `organizer`, `reservation`, `payment`, `coupon`, `audit`로 나눕니다.
- 도메인 간 참조는 상대 도메인의 공개 `api` 패키지만 사용하며 엔티티·리포지토리·내부 서비스는 직접 참조하지 않습니다.

## Spring과 테스트

- 생성자 주입을 사용하고 필드 주입은 사용하지 않습니다.
- 설정값은 환경 변수 또는 설정 파일로 주입하고 비밀값을 소스에 적지 않습니다.
- 테스트 이름은 검증하는 동작이 드러나게 작성합니다.
- 도메인 경계는 ArchUnit으로, PostgreSQL 연동은 Testcontainers로 검증합니다.
- 테스트를 수정할 때는 변경된 동작을 재현하는 테스트를 같은 작업 단위에 포함합니다.

## Gradle

- 라이브러리와 플러그인 버전은 [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml)에서 관리합니다.
- Gradle 명령은 `yonghwan/`에서 실행합니다.
- Java 코드 스타일은 Checkstyle로 검사하며 규칙은 [`config/checkstyle/checkstyle.xml`](../../config/checkstyle/checkstyle.xml)에 둡니다.
- 코드 스타일 검사는 테스트보다 먼저 실행합니다. `lint`가 실패하면 테스트를 실행하지 않습니다.
- 코드 스타일만 검사하려면 `bash ./gradlew lint --no-daemon --stacktrace`를 사용합니다.
- 로컬 전체 검증은 `bash ./gradlew build --no-daemon --stacktrace`를 사용합니다.

Checkstyle은 명명, import, 빈 줄, 줄 길이, 중괄호와 같은 정적 형식을 검사합니다. 도메인 경계와 테스트 동작은 ArchUnit·JUnit 테스트로 검증하며, 생성자 주입 같은 의미 규칙은 코드 리뷰로 확인합니다.
