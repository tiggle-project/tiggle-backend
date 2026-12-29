# ADR-003: Presentation 요청 DTO와 Application Command 분리 기준

- **상태**: Accepted
- **작성일**: 2026-12-15
- **최종 갱신일**: 2026-12-26 (Command DTO 명명 일관화를 위해 `IssueImagePresignedUrlCommand`를 `CreateImagePresignedUrlCommand`로 통일)
- **관련 범위**: 전 도메인 공통 계층 경계 기준 및 M1-2 `organizer` 도메인 (`CreateEventCommand`, `UpdateEventCommand`, `CreateScheduleCommand`, `ReplaceSeatLayoutCommand`, `CreateImagePresignedUrlCommand`, `EventSearchCondition`, `OrganizerEventCommandService`, `OrganizerEventQueryService`)

## 1. 배경 (Context)

Tiggle 백엔드는 `DomainBoundaryArchTest`로 도메인 내부 4계층(`presentation`, `application`, `domain`, `infrastructure`) 사이의 순환 참조를 금지하고 있습니다([ADR-002](ADR-002-domain-port-and-layer-cycle-prevention.md) 참조).

M1-2 U2에서 주최자 행사 등록과 부분 수정 API(`POST /api/v1/organizer/events`, `PATCH /api/v1/organizer/events/{eventId}`)를 구현하면서 다음과 같은 설계 고민이 생겼습니다.

- `OrganizerEventController`(`presentation`)가 `OrganizerEventCommandService`(`application`, U4에서 명령과 조회 책임 분리로 `OrganizerEventQueryService`와 분리됨)를 호출할 때, `UpdateEventRequest`(`presentation`)를 그대로 넘기면 `presentation`과 `application` 사이에 패키지 순환 참조가 발생합니다.
- 순환 참조를 피하기 위해 `updateEvent(Long organizerId, Long eventId, String title, String description, String venue, EventCategory category)`처럼 모든 필드를 개별 파라미터로 풀어 넘기면 파라미터가 6개로 늘어나고, 같은 타입(`Long` 2개, `String` 3개)이 연속 나열되어 호출 실수 위험과 가독성 저하가 발생합니다.
- 반면 `application` 계층에 별도의 `*Command` `record`를 두자니 초기 CRUD 단계에서는 `presentation`의 `*Request`와 필드가 동일해 중복처럼 보이고, 도메인 VO(Value Object)와 역할이 혼동될 여지가 있었습니다.

이에 따라 `presentation` 요청 DTO, `application` Command DTO, `domain` VO와 조회 조건 객체의 역할 경계 및 Command 도입 기준을 전 도메인 공통 기준으로 명문화할 필요가 생겼습니다.

## 2. 결정 (Decision)

### 2.1 세 객체의 계층과 책임 구분

- **`presentation` 요청 및 응답 DTO (`*Request`, `*Response`)**: HTTP, JSON 직렬화, Bean Validation(`@NotBlank`, `@Pattern`, `@Size`), Swagger 문서화처럼 **외부 통신 프로토콜과 클라이언트 스펙에 결합된 계약**을 담당합니다.
- **`application` 명령 DTO (`*Command`)**: 도메인 개념이 아니라 **특정 유스케이스를 실행하기 위해 외부에서 넘겨받는 입력 데이터 계약**을 담당합니다. `UpdateEventCommand`처럼 부분 수정을 위해 `null` 필드를 허용하고 `hasAnyField()` 같은 유스케이스 입력 판별 헬퍼를 가질 수 있습니다.
- **`domain` 값 객체 및 조회 조건 객체 (VO, `*Condition`)**: 도메인 자체의 개념을 표현하며 생성 시점에 **스스로 불변식과 유효성을 보장하는 객체**(예: 금액, 이메일, 좌석 좌표, 판매 기간)와, `domain` 리포지토리 포트(`EventSearchRepository` 등)의 입력으로 직접 전달되는 동적 조회 조건 객체(`EventSearchCondition`)를 `domain` 계층에 둡니다. 리포지토리 포트가 `domain`에 있으므로 조회 조건 객체를 `application`에 두면 `domain -> application` 역참조가 발생하기 때문입니다.

### 2.2 `application` Command 도입 기준과 배치

- **파라미터가 1개에서 3개까지인 단순 유스케이스**: 별도 Command를 만들지 않고 원시 타입이나 도메인 타입 파라미터를 그대로 전달합니다(예: `MemberService.updateMemberRole(Long memberId, AssignableRole targetRole)`, `OrganizerEventImageService.registerImage(Long organizerId, Long eventId, String objectKey)`).
- **파라미터가 4개 이상이거나 추후 필드가 늘어날 여지가 있는 등록과 수정 유스케이스**: `application` 패키지에 별도 파일의 Java `record`로 `*Command`를 정의합니다(예: `CreateEventCommand`, `UpdateEventCommand`, `CreateScheduleCommand`, `ReplaceSeatLayoutCommand`, `CreateImagePresignedUrlCommand`). 동적 검색처럼 리포지토리 포트에 직접 넘기는 조회 조건은 `domain` 패키지의 `*Condition`(`EventSearchCondition`)으로 정의해 계층 단방향 의존성을 지킵니다.
- **변환 위치**: `presentation`의 `*Request`가 `toCommand()` 메서드로 `application`의 `*Command`를 생성해 서비스에 전달합니다. 이로써 `presentation -> application -> domain` 단방향 의존성을 유지합니다.
- **배치 방식**: 서비스 내부 중첩 `record` 대신 `application` 패키지의 별도 파일로 작성해 서비스 클래스의 비대화를 막고 기존 `auth.domain` 값 객체 및 `auth.presentation` DTO의 파일당 1개 `record` 컨벤션과 일관성을 유지합니다.

## 3. 검토한 대안 (Alternatives Considered)

1. **`presentation`의 `*Request`를 서비스까지 그대로 전달**
   - 장점: 필드가 같은 초기 CRUD 단계에서 DTO 중복과 `toCommand()` 변환 코드를 없앨 수 있습니다.
   - 기각 이유: `DomainBoundaryArchTest`의 도메인 내부 계층 순환 금지 규칙에 위배되며, 서비스가 HTTP 전용 검증과 JSON 스펙에 직접 결합되어 API 버전 분리나 Kafka 컨슈머, 배치 같은 비웹(non-HTTP) 진입점에서 재사용하기 어려워집니다.
2. **모든 필드를 서비스 메서드의 개별 파라미터로 나열**
   - 장점: 별도 Command 파일이 늘어나지 않습니다.
   - 기각 이유: 파라미터가 5~6개 이상으로 늘어나면 가독성이 떨어지고, 같은 타입 인자가 연속 나열될 때 순서 실수를 컴파일러가 잡지 못합니다. 실제로 U3 좌석 일괄 등록(`ReplaceSeatLayoutCommand`)과 U5 동적 검색(`EventSearchCondition`)처럼 입력이 복잡한 유스케이스에서는 개별 파라미터 나열 시 유지보수 비용이 급격히 커집니다.
3. **서비스 클래스 내부에 중첩 `public record`로 Command 정의**
   - 장점: 파일 개수가 늘어나지 않고 해당 서비스 전용이라는 소속이 바로 보입니다.
   - 기각 이유: 서비스 메서드가 늘어나면 파일 하단에 DTO 정의가 쌓여 비즈니스 흐름 가독성이 떨어지고, 서비스 분리(Command와 Query 분리 등) 시 호출부의 `ServiceName.CommandName` 참조를 모두 수정해야 합니다. 실제로 U4에서 `OrganizerEventCommandService`와 `OrganizerEventQueryService`로 분리할 때, 별도 파일로 둔 Command 덕분에 호출부 경로 변경을 피할 수 있었습니다.

## 4. 결과 및 트레이드오프 (Consequences)

- **장점**:
  - API 스펙 변경 축(`presentation`)과 비즈니스 유스케이스 변경 축(`application`)이 분리되어, 향후 API v2 도입이나 Kafka(M3-2) 및 정산 배치(M10) 등 비웹 진입점 추가 시 서비스를 수정 없이 재사용할 수 있습니다.
  - 컨트롤러가 `@PathVariable`, `@CurrentMemberId`, `@RequestBody` 등 흩어진 웹 입력을 조합해 서비스에 전달할 때 깔끔한 유스케이스 계약을 유지할 수 있습니다.
  - `UpdateEventCommand.hasAnyField()`처럼 부분 수정 입력 검증을 `application` 한 곳으로 모아 컨트롤러와 서비스 간의 중복 검사를 제거했습니다.
- **단점 및 완화 방안**:
  - 초기 단순 CRUD API에서는 `*Request`와 `*Command`의 필드가 유사해 파일 수와 매핑 코드가 소폭 늘어납니다. 다만 Java 21 `record`로 5~10줄 이내로 간결하게 작성하고, 파라미터 1~3개 수준의 단순 메서드에는 도입하지 않는 기준으로 과도한 추상화를 방지합니다.
