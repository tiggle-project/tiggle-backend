# 아키텍처 컨벤션

이 문서는 Tiggle 백엔드의 멀티모듈 진화 방향, 모듈형 모놀리스 패키지 구조, 도메인 경계 규칙, 동시성 확장 원칙을 정의합니다.

## 1. 멀티모듈과 모듈형 모놀리스 구조

- Gradle 멀티모듈 구조를 기본으로 사용하며, M0에서는 단일 실행 모듈 `ticketing-core`(기본 패키지 `com.tiggle.core`)로 시작합니다.
- 추후 별도 프로세스로 분리할 모듈(`mock-pg`, `notification-service`, `settlement-batch` 등)은 해당 마일스톤에 진입할 때 하위 모듈로 추가합니다.
- `ticketing-core` 내부는 하나의 서버 안에서 도메인별 경계를 엄격히 유지하는 **모듈형 모놀리스**로 구성합니다.

## 2. 도메인 구분

`ticketing-core`는 팀 공통 기준에 따라 아래 6개 도메인 패키지로 나눕니다.

- `com.tiggle.core.auth`: 회원, 인증, 인가, 토큰 관리
- `com.tiggle.core.organizer`: 주최자, 행사, 회차, 좌석 관리
- `com.tiggle.core.reservation`: 좌석 선점, 예약 생성, 만료, 취소
- `com.tiggle.core.payment`: 결제 승인과 취소, PG 연동
- `com.tiggle.core.coupon`: 쿠폰 발급, 사용, 재고 관리
- `com.tiggle.core.audit`: 감사 이력 및 운영 추적

## 3. 도메인 간 참조 경계 (공개 창구 방식)

- 다른 도메인에 기능을 제공해야 할 때는 해당 도메인의 `api` 패키지(예: `com.tiggle.core.reservation.api`)에 공개 인터페이스와 불변 DTO(`record`)만 배치합니다.
- 다른 도메인은 대상 도메인의 `api` 패키지만 참조할 수 있으며, `domain`(엔티티와 리포지토리), `application`, `infrastructure`, `presentation` 패키지를 직접 참조하지 않습니다.
- 도메인 간 순환 참조를 금지합니다.
- 추후 특정 도메인을 별도 서버로 분리할 때 호출 측 코드는 유지하고 `api` 인터페이스 구현체만 원격 호출(HTTP, Kafka)로 교체할 수 있도록 경계를 유지합니다.

## 4. 도메인 내부 계층 구조

각 도메인 패키지는 실용적 도메인 중심 레이어드 구조를 따릅니다.

- `api`: 다른 도메인에 공개하는 조회와 명령 인터페이스와 DTO(`record`)
- `presentation`: HTTP 요청과 응답을 처리하는 Controller와 API 전용 요청 및 응답 DTO
- `application`: 유스케이스 조합과 트랜잭션 경계를 담당하는 Service 및 `api` 인터페이스 구현체
- `domain`: 핵심 비즈니스 규칙, 상태 전이, JPA 엔티티, 도메인 예외, 리포지토리 계약
- `infrastructure`: QueryDSL 구현체, Redis와 Kafka 및 외부 API 어댑터, 동시성 락 구현체

### 계층 의존 방향

- `presentation` → `application` → `domain` 방향을 기본으로 하며, `domain`은 `presentation`이나 `infrastructure`에 의존하지 않습니다.
- `infrastructure`는 `domain` 또는 `application`이 정의한 계약을 구현합니다.

### 계층 내부 패키지 구성 원칙

- `domain`을 포함한 각 계층 패키지 내부는 기본적으로 평면(flat)으로 유지합니다.
- 기본은 평면으로 유지하고, 파일 수가 25개에서 30개 이상으로 커져 탐색이 실제로 불편해질 때만 기술적 종류(`entity`, `enums`, `repository`)가 아니라 비즈니스 개념별(예: `event`, `image`, `schedule`, `seat`) 하위 패키지로 분리합니다.

## 5. 공용 패키지 (`com.tiggle.core.common`) 허용 범위

- `common`에는 도메인에 종속되지 않는 기술과 인프라 공통 코드만 둡니다.
  - 허용 대상: 공통 예외 베이스, 공통 API 응답 포맷, 전역 Spring 설정(`config`), `BaseTimeEntity`, 시간과 ID 생성 유틸
  - 금지 대상: 특정 도메인의 엔티티, 비즈니스 규칙, 도메인 전용 상수와 열거형

## 6. 도메인 간 DB와 JPA 간접 참조 원칙

- 물리적으로는 단일 PostgreSQL 데이터베이스를 사용하더라도, 서로 다른 도메인의 엔티티 사이에 JPA 직접 연관 매핑(`@ManyToOne`, `@OneToMany` 등)을 걸지 않습니다.
- 다른 도메인의 리소스를 가리킬 때는 외래 키 객체 참조 대신 **식별자(ID 값)**로 간접 참조합니다.

## 7. 동시성 제어 전략 확장 구조

- M2에서 M3 단계에서 동일한 조건으로 5가지 동시성 제어 전략(비관적 락, 낙관적 락, Redisson 분산 락, Redis Lua, 대기열과 Lua와 Outbox와 Kafka)을 비교할 수 있도록, 동시성 제어 진입점은 전략 인터페이스로 추상화합니다.
- 활성 전략은 코드 분기 하드코딩 대신 설정 프로퍼티(예: `tiggle.concurrency.strategy`)와 스프링 빈 구성으로 교체할 수 있게 설계합니다.

## 8. 자동 검증 (ArchUnit)

- `com.tngtech.archunit:archunit-junit5` 기반의 `DomainBoundaryArchTest`로 공개 창구(`api`) 경계와 도메인 간 순환 참조 금지, `common`의 도메인 역참조 금지, 도메인 내부 계층 의존 방향(`domain`과 `api`의 상위 및 내부 계층 참조 금지, `application`의 `infrastructure`, `presentation` 및 HTTP 웹 프레임워크 타입 의존 금지, `presentation`과 `infrastructure` 간 상호 참조 금지, `presentation`의 JPA `@Entity` 직접 의존 금지, 내부 계층 순환 참조 금지), 그리고 컨트롤러의 Swagger `*Docs` 분리 규칙을 `./gradlew check`에서 자동 검증합니다. 포트 도입 기준과 계층 경계 상세 배경은 [ADR-002](../adr/ADR-002-domain-port-and-layer-cycle-prevention.md)를 참고합니다.
