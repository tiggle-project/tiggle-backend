# ADR-002: 도메인 포트 도입 기준 및 도메인 내부 계층 순환 차단

- **상태**: Accepted
- **작성일**: 2026-12-10
- **갱신일**: 2026-12-24 (`BL-011` 및 후속 정비로 `RefreshTokenCookieProvider` 포트 분리, `presentation` → `infrastructure` 금지 및 `application`의 HTTP 웹 타입 의존 금지 규칙을 반영)
- **관련 범위**: 전 도메인 공통 아키텍처 기준 및 M1-1 `auth` 도메인 (`TokenProvider`, `DomainBoundaryArchTest`)

## 1. 배경 (Context)

Tiggle 백엔드는 단일 실행 모듈(`ticketing-core`) 안에서 도메인별 경계와 4계층 구조(`presentation`, `application`, `domain`, `infrastructure`)를 유지하는 모듈형 모놀리스로 구성되어 있습니다. M1-1에서 Google OAuth2 로그인과 JWT 토큰 발급을 구현하면서 `auth` 도메인 내부에 다음과 같은 패키지 의존 구조가 형성되었습니다.

- `auth.infrastructure`에 외부 요청을 받아 서비스를 호출하는 인바운드 보안 어댑터(`SecurityConfig`, `OAuth2AuthenticationSuccessHandler`, `CustomOAuth2UserService`)와, 서비스가 호출하는 아웃바운드 기술 구현체(`JwtTokenProvider`, `RedisRefreshTokenStore`, `RedisAccessTokenBlacklistStore`)가 함께 배치되었습니다.
- 초기 U3 단계에서는 JWT 구현체를 다른 토큰 포맷으로 교체할 가능성이 낮다는 이유로 `JwtTokenProvider`에 인터페이스를 두지 않았습니다.
- 그 결과 `OAuth2AuthenticationSuccessHandler`(`infrastructure`) → `AuthTokenService`(`application`) → `JwtTokenProvider`(`infrastructure`) 경로가 만들어지며 `auth.application`과 `auth.infrastructure` 사이에 패키지 순환 의존이 발생했습니다.

M1-1 PR 전 코드 리뷰에서 `DomainBoundaryArchTest`에 **도메인 내부 계층 간 순환 참조 금지**와 **`infrastructure`에서 `presentation`으로의 참조 금지** 규칙을 추가하기로 결정하면서, 이 순환을 어떻게 해소하고 구현체가 하나뿐인 기술 클래스에 어떤 기준으로 포트를 둘지 명확히 정할 필요가 생겼습니다.

## 2. 결정 (Decision)

### 2.1 단일 구현체 포트 인터페이스 도입 기준

- **기본 원칙**: 같은 계층 내부의 서비스나 유틸리티는 구현체가 하나라면 관성적인 1:1 인터페이스(`*Service`와 `*ServiceImpl` 쌍 등)를 만들지 않고 구체 클래스를 그대로 사용합니다.
- **예외적 포트 도입 기준**: 구현체가 하나뿐이더라도 아래 두 조건 중 하나에 해당하면 `domain`(또는 `application`)에 얇은 포트 인터페이스를 두고 `infrastructure`가 구현하는 의존성 역전(DIP)을 적용합니다.
  1. `application` 계층이 `infrastructure` 경계를 넘어야 해 도메인 내부 계층 간 패키지 순환이 발생하는 지점
  2. 외부 라이브러리(`jjwt`)나 외부 시스템(DB, Redis, PG HTTP 클라이언트, Kafka 등)을 `domain`과 `application`에서 격리해 테스트 용이성과 변경 파급 차단을 확보해야 하는 지점

### 2.2 `auth` 도메인 적용 및 ArchUnit 자동 검증

- `auth.domain.TokenProvider`(`issueAccessToken`, `issueRefreshToken`, `parse` 메서드 3개) 포트를 도입하고 `auth.infrastructure.JwtTokenProvider`가 이를 구현하도록 전환합니다. 이로써 `auth.application`에서 `auth.infrastructure`로 향하는 의존을 완전히 제거합니다.
- `OAuth2AuthenticationSuccessHandler`는 `TokenResponse`(`presentation`) JSON 대신 Refresh Token `HttpOnly` 쿠키 발급과 프론트엔드 콜백 URL로의 `302 Found` 리다이렉트로 전환해 `infrastructure` → `presentation` 참조를 없앱니다. `RefreshTokenCookieManager`와 `AuthCookieProperties`는 `auth.infrastructure`에 두되, `auth.application`에 프레임워크 독립적인 `RefreshTokenCookieSpec`을 반환하는 `RefreshTokenCookieProvider` 포트를 도입해 `presentation`과 `OAuth2AuthenticationSuccessHandler`가 모두 해당 포트에만 의존하도록 분리했습니다. 이로써 `presentation` → `infrastructure` 직접 참조도 함께 제거합니다.
- `DomainBoundaryArchTest`에 `domainInternalLayersAreFreeOfCycles`(도메인 내부 계층 간 순환 참조 금지), `infrastructureLayerDoesNotDependOnPresentationLayer`(`infrastructure` → `presentation` 참조 금지), `presentationLayerDoesNotDependOnInfrastructureLayer`(`presentation` → `infrastructure` 참조 금지), `applicationLayerDoesNotDependOnHttpWebTypes`(`application` 계층의 HTTP 웹 프레임워크 타입 의존 금지) 규칙을 포함해 `./gradlew check`에서 예외 없이 자동 검증합니다.

## 3. 검토한 대안 (Alternatives Considered)

1. **OAuth2 인바운드 핸들러와 서비스를 `presentation`으로 이동하고 `JwtTokenProvider`를 구체 클래스로 유지**
   - 장점: 교체 가능성이 낮은 `JwtTokenProvider`에 1:1 인터페이스를 추가하지 않아도 됩니다.
   - 기각 이유: `SecurityConfig`(`infrastructure`)가 `OAuth2AuthenticationSuccessHandler`와 `CustomOAuth2UserService`를 주입받기 때문에, 핸들러와 서비스를 `presentation`으로 옮기면 `SecurityConfig`가 `presentation`을 참조하게 되어 `infrastructure` → `presentation` 금지 규칙에 다시 충돌합니다. Spring Security 설정 전체를 `infrastructure`에 응집해 두기 어렵습니다.
2. **`JwtTokenProvider`를 그대로 두고 `auth` 도메인만 ArchUnit 순환 금지 규칙에서 예외 허용**
   - 장점: 인터페이스 파일 추가 없이 기존 코드를 그대로 유지할 수 있습니다.
   - 기각 이유: 첫 도메인인 `auth`에서 예외 조항을 열어 두면 앞으로 추가될 `organizer`, `reservation`, `payment`, `coupon`, `audit` 도메인에서도 `application` → `infrastructure` 직접 참조가 관성처럼 퍼져 아키텍처 자동 검증의 일관성과 강제력이 무너집니다.
3. **모든 서비스와 기술 클래스에 1:1 인터페이스를 일괄 도입**
   - 장점: 모든 의존성이 인터페이스를 거치므로 규칙이 단순합니다.
   - 기각 이유: 같은 계층 내부의 기계적 1:1 인터페이스는 계층 경계 보호나 외부 기술 격리 효과 없이 파일 수와 코드 탐색 비용만 늘리는 과도한 추상화입니다.

## 4. 결과 및 트레이드오프 (Consequences)

- **장점**:
  - `auth` 도메인에서 `TokenProvider`, `RefreshTokenStore`, `AccessTokenBlacklistStore`가 모두 동일한 `domain` 포트 패턴으로 통일됩니다.
  - 예외 조항 없이 전 도메인의 내부 계층 순환과 `infrastructure` → `presentation` 역참조를 ArchUnit으로 자동 차단할 수 있어, M1-2 이후 추가될 5개 도메인의 일관된 설계 기준선이 됩니다.
  - `AuthTokenService`가 `jjwt` 구현 디테일에서 분리되어 순수 도메인 계약만으로 단위 테스트할 수 있으며, 추후 HS256에서 RS256 및 JWKS 기반 서명으로 변경되어도 `application` 계층은 영향을 받지 않습니다.
- **단점 및 완화 방안**:
  - 단일 구현체 인터페이스 추가로 IDE에서 구현체로 한 번 더 이동해야 하는 작은 읽기 비용이 발생합니다. 다만 `TokenProvider`는 메서드 3개뿐인 얇은 계약이며, 포트 도입 대상을 계층 경계와 외부 기술 격리 지점으로 엄격히 제한해 추상화 비용을 최소화합니다.
