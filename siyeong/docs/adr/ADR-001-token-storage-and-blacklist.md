# ADR-001: Refresh Token 저장 위치와 Access Token 블랙리스트

- **상태:** 채택
- **날짜:** 2026-12-29
- **작성자:** 시영
- **관련 기능:** AUTH-02, AUTH-03, AUTH-05

## 배경

M1-1 작업 4·5는 Refresh Token 회전과 재사용 감지, 로그아웃 뒤 남은 Access Token 거절을 요구합니다. 필요한 성질은 아래와 같습니다.

- Refresh Token은 한 번만 쓸 수 있어야 하고, 같은 토큰으로 동시에 재발급을 요청해도 한 요청만 성공해야 합니다.
- 이미 쓴 Refresh Token이 다시 오면 그 회원의 모든 세션(다른 기기 포함)을 끊어야 합니다.
- Access Token은 서버에 저장하지 않으므로, 로그아웃·탈퇴 뒤 남은 수명(최대 15분) 동안은 따로 거절해야 합니다.
- 모든 데이터에 자연스러운 만료 시각이 있습니다(Refresh Token 14일, 블랙리스트 15분).

## 검토한 선택지

1. **PostgreSQL 테이블에 Refresh Token, 블랙리스트도 테이블:** 트랜잭션과 조건부 UPDATE로 회전을 원자적으로 만들 수 있고 인프라가 늘지 않습니다. 대신 만료된 행을 지우는 배치가 필요하고, 인증된 모든 요청이 블랙리스트 조회로 DB를 한 번 더 칩니다.
2. **Redis에 Refresh Token과 블랙리스트를 모두 저장:** 키마다 TTL을 걸어 만료 정리가 필요 없고, 요청마다 하는 블랙리스트 조회가 가볍습니다. 회전의 원자성은 Lua 스크립트로 만듭니다. Redis가 데이터를 잃으면 모든 회원이 다시 로그인해야 합니다.
3. **Refresh Token은 PostgreSQL, 블랙리스트만 Redis:** Refresh Token은 잃지 않지만 저장소가 둘로 나뉘어 회전·세션 끊기 로직이 두 곳을 오가고, 테스트에도 두 저장소의 상태를 맞춰야 합니다.

## 결정

선택지 2, Redis에 모두 저장합니다.

- `auth:rt:{jti}`: 해시(`memberId`, `state`). `state`는 `ACTIVE` 또는 `USED`, TTL은 Refresh Token 수명입니다. 쓴 토큰도 만료될 때까지 `USED`로 남겨 재사용을 알아챕니다.
- `auth:member-rt:{memberId}`: 회원의 jti 집합. 모든 세션을 끊을 때 이 집합으로 토큰을 한 번에 지웁니다.
- `auth:bl:{jti}`: 블랙리스트에 오른 Access Token. TTL은 그 토큰의 남은 수명입니다.
- `auth:session-version:{memberId}`: 세션 버전. Access Token에 발급 당시 버전(`sv`)을 넣고, 모든 세션을 끊을 때 버전을 올려 그보다 낮은 토큰을 인증 필터에서 거절합니다. TTL은 Access Token 수명입니다. 키가 사라질 무렵에는 버전을 올리기 전에 발급한 토큰도 모두 만료돼 있습니다.
- 재발급의 "확인 후 `USED`로 바꾸기"는 Lua 스크립트 하나로 실행합니다(`RedisRefreshTokenStore`).

## 이유와 감수한 단점

- 세 가지 데이터 모두 짧은 수명이 있어 TTL이 정리를 대신해 주고, 팀 기술 스택에도 M1부터 Redis가 블랙리스트 용도로 들어가 있습니다.
- 회전은 Lua로 원자적으로 처리해, 같은 토큰으로 동시에 두 요청이 와도 한 요청만 `ROTATED`를 받고 다른 요청은 재사용으로 처리됩니다.
- 다른 기기의 Access Token까지 바로 끊기 위해 블랙리스트 대신 세션 버전을 썼습니다. Access Token의 jti를 모두 저장하지 않아도 되지만, 인증된 요청마다 Redis 조회가 두 번(블랙리스트, 세션 버전) 일어납니다.
- Redis 데이터가 사라지면 모든 회원이 다시 로그인해야 합니다. 지금 단계에서는 받아들일 수 있다고 봤고, 운영 단계(M6)에서 영속성 설정을 다시 봅니다.

## 검증 방법

- `TokenRefreshApiTest`: 정상 회전, 재사용 감지 후 다른 기기의 Refresh Token·Access Token까지 거절, 다시 로그인하면 새 세션 정상 동작
- `LogoutApiTest`: 로그아웃 뒤 같은 Access Token 401, 블랙리스트 TTL이 15분 이하, 지운 Refresh Token으로 재발급 불가
- `WithdrawApiTest`: 탈퇴 뒤 남은 토큰 모두 거절
- 모두 Testcontainers의 PostgreSQL 16, Redis 7 컨테이너 위에서 실행합니다.
