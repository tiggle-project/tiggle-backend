# API, 예외, 트랜잭션 컨벤션

이 문서는 REST API 응답 형식, RFC 9457 기반 에러 처리, 페이지네이션, 시간 표기, 예외 계층 및 트랜잭션 경계 규칙을 정의합니다.

> 에러 응답 형식, 페이지네이션, 시간 표기는 팀 공통 정책이 공식 확정되기 전까지 개인 구현 기준선(팀 안건 제안 초안)으로 적용합니다.

## 1. API 경로와 성공 응답 형식

- 모든 외부 HTTP API는 `/api/v1/...` 경로 버저닝을 사용합니다.
- 성공 응답은 별도의 공통 래퍼(`ApiResponse<T>`)로 감싸지 않고 **HTTP 상태 코드(`200`, `201`, `204`)와 리소스 DTO 본문을 직접 반환**합니다.
- 생성(`POST`) 성공 시 가능한 경우 `201 Created`와 `Location` 헤더를 함께 반환합니다.

## 2. 에러 응답 형식 (RFC 9457 `ProblemDetail` 확장)

- 모든 오류 응답은 `application/problem+json` 미디어 타입과 Spring의 RFC 9457 `ProblemDetail` 구조를 기본으로 사용합니다.
- 표준 필드(`type`, `title`, `status`, `detail`, `instance`)에 아래 커스텀 확장 필드를 추가합니다.
  - `code`: 클라이언트가 분기 처리할 수 있는 도메인 에러 코드 (예: `RSV_SEAT_ALREADY_HELD`, `COMMON_INVALID_INPUT`)
  - `timestamp`: 오류 발생 시각 (UTC ISO-8601)
  - `errors`: 입력값 검증 실패(`400 Bad Request`) 시에만 포함하는 필드별 오류 목록 (`[{ "field": "seatIds", "reason": "..." }]`)

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "이미 선점된 좌석입니다.",
  "instance": "/api/v1/reservations",
  "code": "RSV_SEAT_ALREADY_HELD",
  "timestamp": "2026-11-30T01:20:00Z"
}
```

## 3. 예외 계층과 에러 코드 규칙

- `com.tiggle.core.common`에 `ErrorCode` 인터페이스(`HttpStatus`, `code`, `defaultMessage`)와 최상위 unchecked 예외 `BusinessException`을 둡니다.
- 각 도메인은 자기 도메인 패키지에 전용 `ErrorCode` enum을 정의합니다. 코드명은 `{도메인접두사}_{의미}` 형식을 따릅니다(예: `AUTH_INVALID_TOKEN`, `RSV_EXPIRED`, `PAY_AMOUNT_MISMATCH`).
- 전역 예외 처리기(`@RestControllerAdvice`) 한 곳에서 `BusinessException`, Bean Validation(`MethodArgumentNotValidException`), 기타 시스템 예외를 `ProblemDetail`로 변환합니다.
- 예상치 못한 시스템 예외는 `500 Internal Server Error`와 일반적인 안내 메시지로 마스킹하며, 내부 스택 트레이스, SQL 오류, 환경 정보는 응답 본문에 절대 노출하지 않습니다.

## 4. 페이지네이션 정책

- Spring Data의 `Page<T>` 구현체를 컨트롤러에서 직접 직렬화하지 않고, `common`의 불변 DTO `PageResponse<T>`로 변환해 반환합니다.
- **오프셋 기반 (기본)**:
  - 요청 파라미터: `page` (0-based, 기본 `0`), `size` (기본 `20`, 최대 `100` 상한 강제), `sort`
  - 응답 필드: `items`, `page`, `size`, `totalElements`, `totalPages`, `hasNext`
- **커서 기반 (대용량 및 실시간 목록 허용)**:
  - 감사 로그나 대용량 피드처럼 깊은 페이지 성능이 중요한 조회에 한해 커서 기반(`cursor`, `size` 요청 / `items`, `nextCursor`, `hasNext` 응답)을 허용합니다.

## 5. 시간 표기와 타임존 정책

- **DB 저장**: PostgreSQL `TIMESTAMPTZ` 컬럼을 사용합니다.
- **Java 표현**: 시점(timestamp)은 `java.time.Instant`를 기본으로 사용합니다. (달력 날짜만 필요할 때만 `LocalDate` 사용)
- **API 직렬화**: 모든 시각은 UTC 기준 ISO-8601 형식(`2026-11-30T01:20:00Z`)으로 직렬화하고 역직렬화합니다. 사용자 화면의 KST(`+09:00`) 표기 변환은 프론트엔드가 담당합니다.

## 6. 트랜잭션 경계 규칙

- `application` 계층의 조회 전용 서비스(`*QueryService`)에는 클래스 수준 `@Transactional(readOnly = true)`를 기본으로 둡니다. 쓰기 전용 서비스(`*CommandService` 등 변경 명령만 다루는 서비스)와 혼합 서비스는 클래스 수준 `@Transactional(readOnly = true)`를 두지 않고, 데이터 변경 메서드에는 `@Transactional`을, 조회 메서드에는 `@Transactional(readOnly = true)`를 각각 명시합니다.
- 외부 네트워크 호출(PG 승인, 소셜 로그인 OAuth2, AWS S3 업로드)은 DB 커넥션 점유를 막기 위해 DB 트랜잭션 바깥에서 수행합니다.
- 분산 락(Redisson 등)을 사용할 때는 **락 획득 → 트랜잭션 시작 → 트랜잭션 커밋 → 락 해제** 순서를 지켜, 커밋 전에 락이 먼저 풀리는 동시성 버그를 방지합니다.
