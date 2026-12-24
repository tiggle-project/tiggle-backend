# ADR-004: 행사 이미지 S3 Presigned URL 업로드 및 운영 규칙

- **상태**: Accepted
- **작성일**: 2026-12-20
- **관련 범위**: M1-2 `organizer` 도메인 행사 이미지 업로드(`ORG-05`), AWS S3 연동 및 LocalStack 개발과 테스트 환경

## 1. 배경 (Context)

주최자 백오피스의 행사 이미지 업로드(`ORG-05`)는 서버가 대용량 이미지 바이트를 직접 중계할 때 발생하는 대역폭과 메모리 소모를 피하기 위해 S3 Presigned URL 방식을 사용합니다. 한편 [m1.md](../milestones/m1.md)의 M1-2 선행 결정은 실제 구현에 앞서 키 보관 방식, IAM 최소 권한 정책, 버킷 구성, 비용 한도, 테스트용 대체물(LocalStack 등) 사용 여부를 문서나 ADR로 확정할 것을 요구합니다.

이 과정에서 아래와 같은 설계 및 운영 과제를 함께 정리해야 했습니다.

- 클라이언트가 Presigned URL 발급 시 선언한 타입이나 크기와 다른 파일을 S3에 업로드하거나, 업로드를 마치지 않은 `objectKey`로 DB 등록을 시도하는 깨진 링크 및 위변조 위험을 어떻게 막을 것인가
- 외부 S3 네트워크 호출(`HeadObject`)이 DB 트랜잭션을 점유하지 않도록 경계를 분리하면서도, 행사당 최대 `5장` 제한과 중복 `objectKey`에 대한 동시 등록 경합을 어떻게 방어할 것인가
- 운영 환경에서 정적 AWS 키 유출을 방지하고 최소 권한과 비용 한도를 지키면서, 로컬 개발과 자동화 테스트에서는 실제 AWS 계정 없이 동일한 S3 계약을 어떻게 검증할 것인가

## 2. 결정 (Decision)

### 2.1 2단계 업로드와 이중 검증 계약

- **1단계 Presigned `PUT` URL 발급 (`POST /api/v1/organizer/events/{eventId}/images/presigned-url`, `200 OK`)**
  - 요청은 `contentType`과 `fileSize`를 받으며, 행사 존재(`404`), 소유자 일치(`403`), 허용 타입(`image/jpeg`, `image/png`, `image/webp`, `400`), 파일 크기(`1B` 이상 `5MB` 이하, `400`), 행사당 등록 개수(`5장` 미만, `409`)를 사전 검증합니다.
  - 서버가 `EventImage.generateObjectKey(eventId, contentType)`로 `events/{eventId}/{uuid}.{ext}` 키를 생성하고, AWS SDK v2 `S3Presigner`로 `Content-Type`과 `Content-Length`를 모두 서명에 포함한 만료 `5분`짜리 Presigned `PUT` URL을 발급합니다.
  - 응답은 `uploadUrl`, `objectKey`, `expiresAt`(UTC ISO-8601), `requiredHeaders`(`{ "Content-Type": "..." }`)를 반환합니다. `Content-Length`는 HTTP 클라이언트가 전송 본문 크기에 맞춰 자동 전송하므로 서명 불일치 파일은 S3 업로드 시점에 1차로 즉시 차단됩니다.
- **2단계 이미지 완료 등록 (`POST /api/v1/organizer/events/{eventId}/images`, `201 Created`, `Location: /api/v1/events/{eventId}`)**
  - 요청 본문은 `objectKey`만 받습니다. 클라이언트가 선언한 `contentType`이나 `fileSize`를 신뢰하지 않고, 서버가 S3 `HeadObject`로 조회한 실제 객체 메타데이터를 단일 진실 원천으로 삼아 허용 타입과 `5MB` 이하 규칙을 2차 검증한 뒤 `event_images`에 저장합니다.
  - 응답은 `id`, `eventId`, `objectKey`, `url`(`EventImageUrlResolver` 조합), `contentType`, `fileSize`, `createdAt`을 반환합니다.
- **회차 상태와 무관한 허용 정책**: 예매 오픈(`OPEN`)이나 마감(`CLOSED`) 회차가 있는 행사에서도 포스터나 현장 안내 이미지 추가를 지원하기 위해 회차 상태별 차단은 두지 않고 행사당 최대 `5장` 제한만 적용합니다.

### 2.2 트랜잭션 경계, 동시성 방어 및 에러 코드 매핑

- **외부 S3 호출의 DB 트랜잭션 분리**: [api-error.md](../harness/api-error.md) 규칙에 따라 `OrganizerEventImageService`에는 클래스 수준 `@Transactional`을 두지 않고, `presignPutObject`와 `HeadObject`를 DB 트랜잭션 바깥에서 수행해 DB 커넥션 점유를 차단합니다.
- **짧은 쓰기 트랜잭션과 낙관적 락**: 완료 등록은 `① 사전 검증(조회) → ② S3 HeadObject 호출 및 메타데이터 검증(트랜잭션 바깥) → ③ TransactionTemplate 짧은 쓰기 트랜잭션`으로 나눕니다. 쓰기 트랜잭션에서는 `EventRepository.findByIdWithOptimisticForceIncrement(eventId)`로 `Event`의 `@Version`을 강제 증가시킨 뒤 `5장` 미만과 `objectKey` 중복 여부를 재검증하고 저장합니다. 4장이 등록된 행사에 5번째 이미지 등록 요청이 동시에 들어오면 한 요청만 성공하고 나머지는 `409 Conflict`(`COMMON_CONFLICT`)로 거절됩니다.
- **에러 코드 매핑 (`OrganizerErrorCode`)**
  - S3에 실제 업로드되지 않은 `objectKey`로 완료 등록 요청 시: `400 Bad Request` (`ORG_IMAGE_NOT_UPLOADED`)로 응답해 경로 리소스(`eventId`) 미존재 `404`와 명확히 구분합니다.
  - 이미 등록된 `objectKey` 중복 등록 또는 `uq_event_images_object_key` 유니크 제약 위반 시: `409 Conflict` (`ORG_DUPLICATE_IMAGE_KEY`)로 응답합니다.
  - S3 네트워크 오류나 예기치 않은 스토리지 장애 시: `502 Bad Gateway` (`ORG_IMAGE_STORAGE_ERROR`)로 응답합니다.

### 2.3 S3 운영 규칙 (키 보관, IAM 최소 권한, 버킷 구성, 비용 한도)

- **자격 증명 및 키 보관**:
  - `S3Properties`(`tiggle.storage.s3.*`)는 `bucket`, `region`, `endpoint`, `pathStyleAccess`, `accessKey`, `secretKey`, `presignedUrlExpiration`을 바인딩합니다.
  - 운영 환경에서는 정적 AWS 키를 코드, 설정 파일, 환경 변수에 저장하지 않고 `accessKey`와 `secretKey`를 비워 두어 AWS SDK의 `DefaultCredentialsProvider`(IAM Role, IRSA 또는 ECS Task Role)를 사용합니다.
  - 로컬 개발과 자동화 테스트에서만 LocalStack용 더미 자격 증명(`StaticCredentialsProvider`)과 커스텀 `endpoint` 및 `pathStyleAccess=true`를 사용합니다.
- **IAM 최소 권한 정책**:
  - 애플리케이션 실행 Role에는 대상 버킷의 `events/*` 프리픽스에 한해 `s3:PutObject`와 `s3:GetObject`(`HeadObject` 호출에 필요)만 허용하며, `s3:ListBucket`, `s3:DeleteBucket`, 전체 리소스 와일드카드(`*`) 권한은 부여하지 않습니다.
- **버킷 구성과 객체 URL 분리**:
  - 버킷 퍼블릭 쓰기는 차단하고, DB에는 `objectKey`만 저장하며 공개 조회 URL은 기존 `StorageProperties`(`tiggle.storage.public-base-url`)와 `EventImageUrlResolver`로 조합합니다. 운영에서는 CloudFront 또는 정적 배포 도메인으로, 로컬에서는 LocalStack 경로(`http://localhost:4566/tiggle-events`)로 연결합니다.
- **고아 객체 정리와 비용 한도**:
  - 파일당 `5MB` 상한, 행사당 `5장` 상한, `Content-Length` 서명 강제로 단일 요청의 과도한 업로드를 1차 차단합니다.
  - 미완료 멀티파트 업로드는 버킷 수명 주기 규칙으로 `1일` 후 자동 중단하고, Presigned URL 발급 후 완료 등록까지 이어지지 않은 고아 객체 정리와 AWS Budgets 월간 비용 상한 알림(스터디 개발 계정 기준 월 `$5` 경보)을 운영 기준으로 둡니다.

### 2.4 로컬 개발과 테스트 대체 전략 (LocalStack)

- **로컬 개발**: [docker-compose.yml](../../docker-compose.yml)에 `localstack` 프로파일을 추가하고 `docker/localstack/init-s3.sh` 스크립트를 `/etc/localstack/init/ready.d/`에 마운트해 컨테이너 기동 시 `tiggle-events` 버킷을 자동 생성합니다.
- **자동화 테스트**: [TestcontainersConfiguration.java](../../ticketing-core/src/test/java/com/tiggle/core/TestcontainersConfiguration.java)는 PostgreSQL과 Redis만 유지하고, S3 통합 테스트에서만 임포트하는 `LocalStackTestcontainersConfiguration`을 별도로 분리합니다. 일반 `@SpringBootTest`는 `application-test.yml`의 S3 더미 기본 설정으로 네트워크 연결 없이 빈만 구성하므로 S3와 무관한 테스트들의 실행 속도와 메모리 효율을 유지합니다.

## 3. 검토한 대안 (Alternatives Considered)

1. **완료 등록 시 `objectKey`, `contentType`, `fileSize`를 모두 받아 `HeadObject`와 대조**
   - 장점: 클라이언트가 선언한 메타데이터와 실제 S3 객체 메타데이터의 불일치를 명시적으로 검출할 수 있습니다.
   - 기각 이유: Presigned URL 서명 단계에서 `Content-Type`과 `Content-Length`를 이미 강제하고 완료 등록 시 서버가 `HeadObject`로 실제 값을 직접 조회하므로, 중복 필드를 받으면 클라이언트 계약과 비교 분기만 불필요하게 복잡해집니다.
2. **Presigned `PUT` 서명에서 `Content-Length`를 제외하고 `Content-Type`만 서명**
   - 장점: 클라이언트 구현 제약이 가장 단순합니다.
   - 기각 이유: 악의적이거나 잘못된 클라이언트가 `5MB`를 크게 초과하는 파일을 S3에 먼저 올린 뒤 완료 등록에서 거절되면 대용량 고아 파일이 버킷에 남아 스토리지와 트래픽 비용을 유발합니다.
3. **공용 `TestcontainersConfiguration`에 `LocalStackContainer`를 직접 통합**
   - 장점: 전체 테스트 실행 시 단일 Spring 컨텍스트를 100% 재사용합니다.
   - 기각 이유: S3와 무관한 단일 테스트를 실행할 때도 매번 LocalStack 컨테이너가 기동해 로컬 개발 피드백 속도와 메모리 부담이 커집니다.
4. **이미지 완료 등록의 5장 제한 동시성 방어에 `Event` `PESSIMISTIC_WRITE` 적용**
   - 장점: 동시 요청 시 뒤 요청이 커밋을 기다린 뒤 정확한 `ORG_EVENT_IMAGE_LIMIT_EXCEEDED`(`409`)를 반환합니다.
   - 기각 이유: 주최자 백오피스의 저경합 특성에 비해 행 잠금 대기가 생기며, U3 좌석 일괄 교체에서 채택한 `OPTIMISTIC_FORCE_INCREMENT` 기준과 일관성이 떨어집니다.

## 4. 결과 및 트레이드오프 (Consequences)

- **장점**:
  - 업로드 시점(서명 검증)과 등록 시점(`HeadObject` 교차 검증)의 이중 방어로 깨진 링크와 허용 외 대용량 파일 등록을 모두 차단합니다.
  - 외부 S3 네트워크 호출을 DB 트랜잭션 바깥으로 분리해 S3 지연이 DB 커넥션 풀 고갈로 번지는 장애를 방지합니다.
  - 실제 AWS 키 없이 LocalStack으로 Presigned `PUT` 업로드와 `HeadObject` 검증의 종단 간 동작을 재현성 있게 검증할 수 있습니다.
- **단점 및 완화 방안**:
  - S3 통합 테스트 전용 컨텍스트가 전체 테스트 실행 시 1개 추가로 기동합니다. S3 통합 테스트 클래스를 최소화하고 비S3 테스트는 기존 공용 컨텍스트를 유지해 전체 테스트 시간 증가를 통제합니다.
  - Presigned URL로 S3에 업로드했지만 클라이언트가 완료 등록을 호출하지 않고 이탈하면 고아 객체가 일시적으로 남을 수 있습니다. 버킷 수명 주기 규칙과 후속 운영 배치로 정리하는 것을 운영 기준으로 명시합니다.
