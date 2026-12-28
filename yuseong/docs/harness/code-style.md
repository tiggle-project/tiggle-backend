# 코드 및 주석 스타일 규칙

이 문서는 **린트나 포매터가 자동으로 잡아내지 못하는 설계, 배치, 의도, 로그 규칙**만 다룹니다. 포맷팅과 기계적인 문법 및 버그 검사는 Spotless, Checkstyle, ErrorProne에 위임합니다.

## Java 21 및 Spring Boot 설계 기준

- **DTO와 값 객체**: 불변 데이터 전달 객체(요청과 응답 DTO, 단순 값 객체)는 Java `record`를 기본으로 사용합니다. 모든 애플리케이션 서비스는 JPA 엔티티 대신 `application` 계층의 결과 `record`를 반환하며, 응답 DTO의 `from(...)` 정적 팩토리 입구에서는 `Objects.requireNonNull`로 null 입력을 검증합니다. OpenAPI 문서 일관성을 위해 요청과 응답 DTO에는 `@Schema`를 부여합니다.
- **Lombok 사용 범위**: `@RequiredArgsConstructor`, `@Slf4j`처럼 보일러플레이트를 줄이는 용도로만 제한적으로 사용합니다. JPA 엔티티에서는 `@Data`, `@Setter`, 무분별한 `@AllArgsConstructor`, 클래스 레벨 `@Builder`를 금지하고 의도가 드러나는 도메인 메서드로 상태를 변경합니다.
- **매개변수 수와 순서 혼동 기준**: Checkstyle의 `ParameterNumber`(`max = 7`)를 8개 이상의 안전망으로 유지하고, 코드 리뷰 단계에서는 매개변수가 5개 이상이거나 같은 타입(`String`, `Long`, `Instant` 등)이 연속되어 순서가 혼동될 위험이 있는지를 함께 확인합니다. 생성자나 정적 팩토리, 그리고 해당 기준에 걸리는 설정 프로퍼티와 값 객체 `record`는 `@Builder` 도입을 우선 검토하고, `*Command`를 받는 변경 유스케이스는 주체와 대상 식별자도 명령 레코드에 함께 담습니다. 일반 메서드는 매개변수 객체(`record`), 값 객체, 메서드를 분리하는 방법을 검토합니다. 다만 조회 결과를 그대로 담는 응답 DTO(`record`)는 필드 수만으로 억지로 쪼개지 않고 의미가 뚜렷한 하위 객체만 분리하며, 단일 호출처인 엔티티 내부 `private static` 검증 메서드는 과도한 래퍼를 만들지 않고 유지할 수 있습니다.
- **메서드 배치 순서**: 클래스 내부에서는 `public` 메서드를 위쪽에 두고, 이를 보조하는 `private` 메서드는 아래쪽에 배치해 공개 계약이 먼저 읽히게 합니다.
- **책임 분리**: 비즈니스 규칙과 상태 전이 검증은 서비스에 몰아넣지 않고 도메인 객체 안으로 응집합니다.

## 주석 작성 규칙

- 코드만 봐도 알 수 있는 "무엇을 하는지"를 설명하는 주석은 쓰지 않습니다.
- 주석은 **왜 이렇게 결정했는지(정책 배경, 동시성 제약, 외부 라이브러리 버그 우회, 의도적인 트레이드오프)**를 남길 때만 작성합니다.
- 메서드 주석과 메서드 내부의 인라인 주석은 `"{목적}을 위해 {동작}합니다."`처럼 목적을 먼저 밝히는 문체로 통일하며, 클래스 주석은 역할을 설명하는 평서문을 기본으로 하되 빈 분리나 정책처럼 특별한 배경이 있을 때만 이유를 앞에 적습니다.
- 임시 우회나 스파이크 전용 제약에는 이유와 해소 조건을 한 줄로 함께 적습니다.
- 코드를 바꿀 때 기존 주석이 사실과 어긋나게 되면 주석도 같은 단위에서 함께 수정하거나 삭제합니다.

## 로그 작성 규칙

- 애플리케이션 로그 메시지(`log.info`, `log.warn`, `log.error` 등)는 한국어로 작성하고, 검색과 추적을 위한 진단 필드는 구조화된 영문 키와 값 형식(`code={}`, `uri={}` 등)으로 함께 남깁니다.

## 계층별 기준 파일 (Exemplar)

세부 스타일 규칙을 문서에 중복 나열하지 않고 아래 기준 파일(`com.tiggle.core` 하위)의 어노테이션, 주석 문체, 네이밍, 응답 구성을 표준으로 삼습니다.

- **도메인 엔티티**: `organizer/domain/Event.java`, `organizer/domain/EventSchedule.java`
- **리포지토리와 동적 검색**: `organizer/domain/EventRepository.java`, `organizer/infrastructure/EventSearchRepositoryImpl.java`
- **명령 및 조회 서비스**: `organizer/application/OrganizerEventCommandService.java`, `organizer/application/EventQueryService.java`
- **컨트롤러와 Swagger 문서**: `organizer/presentation/OrganizerEventController.java`, `organizer/presentation/OrganizerEventControllerDocs.java`
- **요청 및 응답 DTO**: `organizer/presentation/CreateEventRequest.java`, `organizer/presentation/EventDetailResponse.java`
- **단위 및 통합 테스트**: `organizer/application/OrganizerEventCommandServiceTest.java`, `organizer/presentation/OrganizerEventIntegrationTest.java`, `organizer/presentation/EventQueryIntegrationTest.java`

## 린트와 정적 분석으로 위임한 영역

포맷팅, 명명, import, 복잡도 상한, 컴파일 타임 버그 패턴은 Spotless, Checkstyle(`config/checkstyle/checkstyle.xml`, `main` 전용), ErrorProne(`main` 전용)으로 자동 강제하며 이 문서에 중복 나열하지 않습니다. 상세 설정과 커스터마이징은 [java-lint-guide.md](../guides/java-lint-guide.md)를, 아키텍처 경계 검증(ArchUnit)은 [architecture.md](architecture.md)를 참고합니다.
