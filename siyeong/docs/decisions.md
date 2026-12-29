# M1-1 개인 결정

M1-1을 구현하면서 정한 개인 결정입니다. 결정한 사람과 날짜, 이유를 함께 남겨 회고에서 다른 팀원의 선택과 비교합니다. 토큰 저장 위치는 [ADR-001](adr/ADR-001-token-storage-and-blacklist.md)에 따로 정리했습니다.

## 소셜 로그인 제공자

- **결정:** Google 하나로 시작합니다. (2026-12-18)
- **이유:** 표준 OIDC라 `sub`, `email`, `name`을 ID 토큰 클레임으로 바로 받고, Spring Security에 기본 등록 정보가 있어 설정이 가장 적습니다. 제공자는 `SocialProvider` enum과 `SocialProfileMapper`의 분기만 늘리면 추가할 수 있게 두었습니다.

## 토큰 수명

- **결정:** Access Token 15분, Refresh Token 14일입니다. (2026-12-18)
- **이유:** Access Token은 서버가 저장하지 않아 발급 후 되돌릴 수 없으므로 짧게 두고, 로그아웃·탈퇴 직후의 남은 수명은 블랙리스트로 막습니다. Refresh Token은 2주 동안 다시 로그인하지 않아도 되게 하되, 회전과 재사용 감지로 탈취 위험을 줄입니다.
- **Refresh Token 만료 방식:** 재발급할 때마다 새 Refresh Token은 다시 14일을 받습니다(슬라이딩). 2주 안에 한 번이라도 쓰면 로그인이 이어지고, 2주 동안 쓰지 않으면 다시 로그인해야 합니다. 최초 로그인부터 14일 고정 방식은 택하지 않았습니다.
- 수명은 `application.yml`의 `tiggle.jwt.access-token-ttl`, `tiggle.jwt.refresh-token-ttl`로 바꿀 수 있습니다.

## 작업 2의 작은 결정

- **가입 로직 위치:** 로그인 성공 핸들러(`OAuth2LoginSuccessHandler`)가 `MemberService`를 부릅니다. 커스텀 `OidcUserService`에서 가입까지 처리하면 사용자 정보 조회와 DB 쓰기가 섞여서, 흐름을 한곳에 모으고 서비스는 Security 타입 없이 `SocialProfile`만 받게 했습니다.
- **토큰 전달 방식:** 성공 핸들러가 두 토큰을 JSON 본문으로 응답합니다. 아직 프런트가 없어 테스트와 확인이 가장 쉽고, 재발급 API도 같은 모양(`refreshToken`을 본문으로 받음)으로 맞췄습니다. 화면을 붙일 때(M5) 리다이렉트나 `HttpOnly` 쿠키 방식으로 바꿀지 다시 봅니다.
- **동시 첫 로그인:** 같은 계정의 첫 로그인이 동시에 두 번 오면 `uq_members_provider_account` 유일 제약이 하나를 막고, 막힌 쪽은 먼저 저장된 회원을 다시 읽습니다.

## 주최자 승인 정책 (작업 7)

- **결정:** 관리자가 `PATCH /api/v1/admin/members/{memberId}/role`로 주최자 권한을 직접 주고 회수합니다. 주최자 신청과 심사 절차는 두지 않았습니다.
- 이 API로 바꿀 수 있는 권한은 `BUYER`와 `ORGANIZER`뿐입니다. `ADMIN`을 주거나 관리자의 권한을 바꾸려 하면 400(`ROLE_NOT_ASSIGNABLE`)입니다. 관리자 계정은 DB에서 직접 지정합니다.
- 권한은 Access Token에 넣지 않고 인증 필터가 요청마다 DB에서 읽습니다. 그래서 권한을 바꾸면 토큰을 다시 받지 않아도 다음 요청부터 바로 적용됩니다. 대신 인증된 요청마다 회원 조회가 한 번 일어납니다(PK 조회).
- 경로 권한에는 계층을 두지 않았습니다. `ADMIN`도 `/api/v1/organizer/**`는 통과하지 못합니다.

## 탈퇴 조건 정책 (작업 8)

- **결정:** 행을 지우지 않고 `status`를 `WITHDRAWN`으로 바꾸고 `withdrawn_at`을 남깁니다(V2 마이그레이션).
- 탈퇴하면 그 회원의 모든 Refresh Token을 지우고, 지금 쓰던 Access Token은 블랙리스트에, 다른 기기의 Access Token은 세션 버전을 올려 거절합니다.
- 같은 소셜 계정으로 다시 로그인하면 403(`WITHDRAWN_MEMBER`)이고 재가입은 허용하지 않습니다. 그래서 `UNIQUE (provider, provider_id)`를 그대로 둡니다. 재가입을 허용하려면 이 제약을 활성 회원끼리만 유일한 부분 인덱스로 바꾸는 새 마이그레이션이 필요합니다.
- 진행 중인 예약이 있으면 탈퇴를 막는 검사는 M1-3 작업 5에서, 탈퇴 이벤트 발행은 M3-2에서 연결합니다. 개인정보 파기 시점은 아직 정하지 않았습니다.
