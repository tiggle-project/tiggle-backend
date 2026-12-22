# AGENTS.md

이 문서는 `yuseong/` 메인 개발 폴더에서 AI 코딩 에이전트와 협업할 때 가장 먼저 읽는 진입점 규칙입니다. 상위 디렉토리의 공통 문서보다 이 폴더 안의 개발·검증 작업에서는 이 문서를 우선 적용합니다.

## 폴더 성격과 작업 기준

- 이 폴더(`yuseong/`)는 Tiggle 백엔드 개인 구현 공간입니다. 기능 범위와 마일스톤 완료 조건은 개인 사본인 [`docs/milestones/`](docs/milestones/README.md)와 상위 [`../docs/feature-spec.md`](../docs/feature-spec.md)를 따릅니다.
- `docs/harness/` 하위의 규칙 문서를 기준으로 아키텍처 경계, API·에러 규격, 작업 단위 설계, 테스트·TDD 전략, 코드 스타일을 일관되게 유지합니다.

## 규칙 우선순위

문서 사이에 충돌이 생기면 아래 순서로 판단합니다.

1. `AGENTS.md` (이 문서)
2. `docs/harness/` 하위 규칙 문서
3. 현재 코드, 테스트, 설정 파일
4. 현재 활성 핸드오프 문서 (`docs/handoff/`)
5. 작업 단위 상세 문서 (`docs/work-units/`) 및 테스트 시나리오 목록 (`docs/test-scenarios/`)

## 세션 시작 절차

1. `git status --short`로 현재 작업 트리 상태를 확인합니다.
2. `docs/handoff/`에서 현재 진행 중인 최신 핸드오프 문서를 읽습니다.
3. 작업에 들어가기 전에 아래 작업 유형별 필수 `docs/harness/` 규칙 문서를 먼저 읽습니다.
   - 코드를 작성하거나 수정하는 모든 작업: [code-style.md](docs/harness/code-style.md), [workflow.md](docs/harness/workflow.md)
   - 테스트 작성 및 TDD 진행: [testing-tdd.md](docs/harness/testing-tdd.md)
   - API, DTO, 예외, 트랜잭션 변경: [api-error.md](docs/harness/api-error.md)
   - 도메인 경계, 스키마, 모듈 구조 변경: [architecture.md](docs/harness/architecture.md)
   - 작업 단위 분할 및 문서 갱신: [work-unit-guide.md](docs/harness/work-unit-guide.md)

## 핵심 작업 원칙

- **계획 승인 후 구현**: 작업 단위 계획을 먼저 합의하고 승인을 받은 뒤에 코드를 작성하거나 수정합니다.
- **기존 계층 컨벤션 우선 참고**: 새 코드, 마이그레이션 SQL, 테스트 파일을 작성할 때는 생성할 유형(Controller, Service, Response DTO, Repository, SQL, Test 등)마다 같은 유형의 기존 파일 1개 이상을 먼저 직접 읽어 생성 방식, 네이밍, 어노테이션, 주석 문체, 예외 처리 컨벤션을 맞추고, 구현 완료 후에도 이웃 파일과 주석 및 어노테이션을 한 번 대조합니다.
- **한 번에 하나의 작업 단위**: 독립적으로 검증 가능한 동작 하나를 단위로 삼아 구현, 검증, 핸드오프 갱신, 보고를 마칩니다.
- **실무 하이브리드 테스트·TDD**: 일반 기능과 인프라 설정은 `docs/test-scenarios/{마일스톤}.md`에 시나리오 목록을 먼저 정리한 뒤 구현하고 테스트로 검증합니다. 핵심 도메인 규칙과 동시성·버그 재현 구간만 선별해 전통적 TDD(Red → Green → Refactor)로 진행합니다.
- **사실 기반 보고**: 실행하지 않은 빌드나 테스트를 통과로 적지 않으며, 실패 시 에러 메시지와 실패 항목을 원문 그대로 전달합니다.

## 하네스 문서 지도

- [architecture.md](docs/harness/architecture.md): 멀티모듈·모듈형 모놀리스 구조, 6개 도메인 경계(공개 창구 방식), 내부 계층 구조, JPA 간접 참조 및 동시성 전략 원칙
- [api-error.md](docs/harness/api-error.md): REST 성공·에러 응답(RFC 9457), 예외 계층, 페이지네이션, UTC 시간 표기 및 트랜잭션 경계 규칙
- [workflow.md](docs/harness/workflow.md): 계획 승인 절차, 구현 후 보고, 리뷰 포인트(`⚑`), 커밋 메시지 제안 규칙
- [work-unit-guide.md](docs/harness/work-unit-guide.md): 작업 단위 분할 기준(이중 가드레일), `docs/work-units/` 표준 6개 항목 템플릿, 작성 생명주기 및 상태 동기화 규칙
- [testing-tdd.md](docs/harness/testing-tdd.md): 실무 하이브리드 테스트 전략, 테스트 시나리오 선문서화, TDD 적용 대상과 입문자 단계 안내, 실행할 테스트 범위
- [code-style.md](docs/harness/code-style.md): 린트가 잡지 못하는 Java 21·Spring Boot 설계·배치·주석 규칙 및 추후 린트 위임 목록
- [handoff-guide.md](docs/harness/handoff-guide.md): 핸드오프 작성·갱신·크기 관리 규칙과 파일 네이밍 기준

## 작업 기록 경로

- `docs/handoff/`: 마일스톤 또는 이슈별 핸드오프 문서 (`handoff-m1-2.md`, `issue-{이슈번호}-handoff.md`)
- `docs/work-units/`: 작업 단위별 구체적인 구현 내용, 변경 파일 및 설계 결정 기록 (마일스톤 단위 `m1-2.md` 또는 이슈 단위 `issue-{이슈번호}.md` 선택)
- `docs/test-scenarios/`: 마일스톤 단위로 구현 전에 합의하는 테스트 체크리스트 (예: `m0.md`, `m1-1.md`, `m1-2.md`)
- `docs/backlog.md`: 마일스톤 간 이월 과제, 후속 연동 및 성능 측정 항목 관리 백로그
- `docs/milestones/`: 개인 작업 기준으로 관리하는 마일스톤 명세 사본 문서
