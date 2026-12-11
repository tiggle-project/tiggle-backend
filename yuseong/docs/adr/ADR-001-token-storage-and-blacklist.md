# ADR-001: 토큰 저장 위치 및 블랙리스트 관리 방식

- **상태**: Accepted
- **작성일**: 2026-12-05 (최종 갱신: 2026-12-11)
- **관련 범위**: M1-1 회원, 인증 및 권한 (`AUTH-01` ~ `AUTH-07`)

## 1. 배경 (Context)

Tiggle 백엔드는 소셜 로그인(Google OAuth2) 이후 Stateless JWT 기반 인증을 사용합니다. Access Token은 10분, Refresh Token은 14일의 수명을 가지며 아래 보안 및 정책 요구사항을 동시에 충족해야 합니다.

- Refresh Token 재발급 시 기존 토큰을 사용 완료 처리하고 새 토큰으로 회전해야 합니다(`AUTH-02`).
- 이미 사용된 Refresh Token의 재요청(탈취 의심)이 탐지되면 해당 사용자의 다른 기기를 포함한 모든 활성 세션을 즉시 차단해야 합니다(`AUTH-02`).
- 로그아웃(`AUTH-03`)과 회원 탈퇴(`AUTH-05`) 직후에는 남은 수명이 있는 Access Token이라도 즉시 무효화되어야 합니다.
- 동시 다발적인 재발급 요청이 들어오더라도 하나의 요청만 성공하고 중복 회전을 허용하지 않아야 합니다.

## 2. 결정 (Decision)

### 2.1 Refresh Token 저장소: Redis 단독 저장 + Lua 원자적 회전

- Refresh Token 세션은 RDB가 아닌 **Redis 단독 저장**으로 관리합니다.
- **키와 값 구조**:
  - 단일 토큰 키: `auth:rt:{jti}` → 값 `ACTIVE:{memberId}` 또는 `USED:{memberId}` (TTL 14일)
  - 사용자 세션 인덱스 ZSET: `auth:user-rt:{memberId}` → 해당 사용자의 세션 `jti`를 만료 시각(epoch millis) score로 저장하는 Sorted Set(`ZSET`, 저장 및 회전 시 `ZREMRANGEBYSCORE`로 만료된 과거 `jti`를 자동 정리하고 키 TTL 14일 갱신)
  - 사용자 Access Token 일괄 무효화 기준 시각 키: `auth:revoked-before:{memberId}` → 재사용 탐지 시각(epoch millis)을 Access Token 수명(10분) TTL로 저장
- **원자적 회전과 재사용 탐지**: `rotate-refresh-token.lua` 스크립트로 다음 연산을 Redis 단일 스레드에서 원자적으로 실행합니다.
  - 키가 없거나 소유자(`memberId`)가 다르면 `NOT_FOUND`를 반환해 다른 회원의 세션을 보호합니다.
  - 값이 `ACTIVE:{memberId}`이면 기존 키를 `SET ... KEEPTTL`로 `USED:{memberId}`로 전이하고, 새 키를 `PSETEX`로 저장한 뒤 사용자 `ZSET`에서 `ZREMRANGEBYSCORE`로 만료된 과거 `jti`를 정리하고 `ZADD`(만료 시각 score)와 `PEXPIRE`로 만료를 연장합니다.
  - 값이 `USED:{memberId}`이면 사용자 `ZSET`의 모든 `jti`를 `ZRANGE 0 -1`로 조회해 토큰 키와 `ZSET` 자체를 일괄 `DEL`하고, `auth:revoked-before:{memberId}` 키에 현재 시각(epoch millis)을 Access Token TTL로 `PSETEX` 기록한 뒤 `REUSED`를 반환합니다.

### 2.2 Access Token 블랙리스트 및 일괄 무효화 조회: Redis 남은 TTL과 `MGET` 단일 조회

- 로그아웃 및 회원 탈퇴 시 Access Token의 `jti`를 `auth:bl:{jti}` 키로 Redis에 등록합니다.
- TTL은 토큰의 남은 만료 시간(최대 10분)으로 설정하며, 이미 만료된 토큰(0 이하 TTL)은 저장하지 않습니다.
- 인증 필터의 무효화 검사는 `MGET` 1회 호출로 `auth:bl:{jti}`와 `auth:revoked-before:{memberId}`를 함께 조회합니다. 단건 블랙리스트에 등록되어 있거나 토큰 발급 시각(`iat_ms`)이 `auth:revoked-before:{memberId}` 이하이면 즉시 차단합니다. 재로그인 시에도 `auth:revoked-before:{memberId}` 키는 삭제하지 않아 탈취된 기존 Access Token이 부활하는 것을 막고, 손상된 기준 시각 값은 Fail-Closed(`true`)로 차단합니다.

### 2.3 JWT 클레임 최소화 및 `iat_ms` 밀리초 정밀도 보존

- JWT는 `jjwt`와 `HS256`으로 서명하고, 클레임에는 `sub`(회원 ID), `jti`, `typ`, `iat`, `iat_ms`, `exp`만 포함합니다.
- RFC 7519 표준 `iat`는 초 단위로 절사되므로 같은 초 안에서 재사용 탐지 직후 정상 재로그인한 토큰이 오탐되는 문제를 막기 위해 밀리초 정밀도의 `iat_ms` 커스텀 클레임을 함께 기록합니다. 파싱 시 `iat_ms`가 없는 구버전 토큰은 표준 `iat`로 폴백해 무중단 배포 호환성을 유지합니다.
- 회원 권한(`role`)과 상태(`ACTIVE`, `WITHDRAWN`)는 토큰에 넣지 않고 인증 필터에서 최신 상태를 조회해 권한 변경(`AUTH-06`)과 탈퇴(`AUTH-05`)가 즉시 반영되도록 합니다.

## 3. 검토한 대안 (Alternatives Considered)

1. **RDB(PostgreSQL) 저장**
   - 장점: 영속성과 ACID 트랜잭션 보장이 뛰어납니다.
   - 기각 이유: 매 재발급과 로그아웃마다 DB 쓰기와 행 락이 발생하고, 만료 토큰 정리 배치를 별도로 운영해야 합니다.
2. **RDB + Redis 하이브리드(Write-Through)**
   - 장점: Redis 장애 시 RDB로 폴백할 수 있습니다.
   - 기각 이유: 두 저장소 간 동기화 복잡도와 회전 시 이중 쓰기 비용이 높아 현재 단계의 복잡도 대비 이점이 작습니다.
3. **Access Token 블랙리스트 미사용(짧은 TTL만 의존)**
   - 장점: 인증 요청마다 Redis 조회를 생략할 수 있습니다.
   - 기각 이유: 로그아웃이나 회원 탈퇴 직후 최대 10분 동안 기존 Access Token이 계속 유효해 즉시 차단 요구사항(`AUTH-03`, `AUTH-05`)을 위반합니다.
4. **Java 측 `StringRedisTemplate` 순차 명령 실행(비-Lua)**
   - 장점: Lua 스크립트를 유지보수하지 않아도 됩니다.
   - 기각 이유: `GET`과 `SET` 사이에 동시 재발급 요청이 끼어들어 두 요청 모두 회전에 성공하는 TOCTOU 레이스 컨디션이 발생합니다.
5. **사용자 세션 인덱스를 단순 Redis `Set`으로 유지**
   - 장점: `SADD`, `SMEMBERS`만으로 구현이 단순합니다.
   - 기각 이유: 장기 활성 사용자가 14일 이내에 반복 로그인하거나 토큰을 계속 회전하면 `auth:user-rt:{memberId}` 키의 TTL이 매번 연장되면서 이미 만료된 과거 `jti`가 `Set` 내부에 계속 누적됩니다. 만료 시각(epoch millis)을 score로 사용하는 `ZSET`으로 전환하면 `save`와 `rotate` 시 `ZREMRANGEBYSCORE`로 만료된 항목을 자동 제거해 인덱스 크기를 안전하게 제한할 수 있습니다.

## 4. 결과 및 트레이드오프 (Consequences)

- **장점**:
  - Redis TTL로 만료된 세션과 블랙리스트가 별도 배치 없이 자동 정리됩니다.
  - Lua 스크립트로 동시 회전 요청의 원자성과 재사용 탐지 일관성을 보장합니다.
  - Access Token 수명이 10분으로 짧아 블랙리스트 메모리 점유 상한이 자연스럽게 제한됩니다.
- **단점 및 완화 방안**:
  - Redis 장애 또는 메모리 초기화 시 활성 Refresh 세션이 사라져 사용자가 재로그인해야 합니다. 운영 환경에서는 Redis 영속화(AOF)와 복제 구성으로 가용성을 보완합니다.
  - 인증이 필요한 모든 API 요청에서 Redis 무효화 조회가 1회 발생합니다. 단건 블랙리스트(`auth:bl:{jti}`)와 일괄 무효화 기준 시각(`auth:revoked-before:{memberId}`)을 단일 `MGET`으로 묶어 조회하므로 추가 네트워크 왕복 없이 지연 영향이 미미합니다.
  - 인증이 필요한 모든 API 요청에서 최신 회원 상태(`ACTIVE`, `WITHDRAWN`)와 권한(`role`)을 확인하기 위해 `JwtAuthenticationFilter`가 `MemberRepository.findById` PK 단건 조회를 1회 수행합니다. 이 방식은 권한 변경과 탈퇴의 즉시 반영 및 Redis 장애 시 최종 안전망을 보장하지만, 티켓팅 오픈과 같은 고트래픽 구간에서는 RDB 커넥션 풀과 CPU 병목으로 이어질 수 있습니다.
    - **측정 지표와 전환 기준 (M2, M3 부하 테스트)**: 부하 테스트 단계에서 HikariCP 커넥션 풀 사용률과 커넥션 획득 대기 시간, `members` PK 단건 조회의 QPS와 DB CPU 비중, 인증 필터 구간의 p95와 p99 응답 지연을 측정합니다. 예시 기준으로 커넥션 풀 사용률이 70%를 지속적으로 초과하거나 인증 필터의 DB 조회가 전체 p95 지연에서 유의미한 비중을 차지하는 병목이 확인되면 Redis 캐시 앞단 도입으로 전환합니다.
    - **권장 전환 설계안**: Cache-Aside 패턴으로 `auth:member-state:{memberId}` 키(값 `{status}:{role}`, 짧은 TTL 1분~5분)를 도입하고, 기존 `MGET` 조회(`auth:bl:{jti}`, `auth:revoked-before:{memberId}`)에 3번째 키로 합쳐 캐시 히트 시 Redis 왕복 1회만으로 무효화 여부와 최신 회원 상태 및 권한을 함께 검증합니다. `MemberService.updateMemberRole`과 `MemberService.withdrawMe`에서는 DB 트랜잭션 커밋 직후 해당 캐시 키를 즉시 삭제(`DEL`)해 변경 사항을 즉시 반영하며, 회원 탈퇴 시에는 `auth:revoked-before:{memberId}`도 함께 기록해 다중 기기에 남은 Access Token을 Redis 앞단에서 즉시 차단하는 방안을 병행합니다. 캐시 미스 시에는 RDB 조회로 폴백하고 캐시를 채워 정합성과 가용성을 함께 유지합니다.
