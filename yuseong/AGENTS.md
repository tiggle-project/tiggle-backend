# AGENTS.md

이 문서는 `yuseong/` 메인 개발 폴더에서 AI 코딩 에이전트와 협업할 때 가장 먼저 읽는 진입점 규칙입니다. 상위 디렉터리의 공통 문서보다 이 폴더 안의 개발과 검증 작업에서는 이 문서를 우선 적용합니다.

## 폴더 성격과 작업 기준

- 이 폴더(`yuseong/`)는 Tiggle 백엔드 개인 구현 공간입니다. 기능 범위와 마일스톤 완료 조건은 개인 사본인 [`docs/milestones/`](docs/milestones/README.md)와 상위 [`../docs/feature-spec.md`](../docs/feature-spec.md)를 따릅니다.
- `docs/harness/` 하위의 규칙 문서를 기준으로 아키텍처 경계, API와 에러 규격, 작업 단위 설계, 테스트와 TDD 전략, 코드 스타일을 일관되게 유지합니다.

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
   - 작업 단위 분할 및 문서 갱신: 전역 `work-unit-guide` 스킬과 [work-unit-guide.md](docs/harness/work-unit-guide.md)

## 핵심 작업 원칙

- **계획 승인 후 구현**: 작업 단위 계획을 먼저 합의하고 승인을 받은 뒤에 코드나 설정 파일을 수정합니다.
- **계층별 기준 파일 참고**: 새 코드, 마이그레이션 SQL, 테스트를 작성할 때는 [code-style.md](docs/harness/code-style.md)의 기준 파일이나 같은 유형의 기존 파일 1개 이상을 먼저 직접 읽어 컨벤션을 맞춥니다.
- **단위 및 소단계 진행**: 독립적으로 검증 가능한 동작 하나를 단위로 삼으며, 복합 단위는 소단계(Step)로 나누어 한 턴에 하나씩 진행합니다.
- **실무 하이브리드 TDD**: 일반 기능과 인프라는 테스트 시나리오를 먼저 문서화하고, 핵심 도메인 규칙과 동시성 및 버그 재현 구간은 전통적 TDD로 진행합니다.

## 하네스 문서 지도

- [architecture.md](docs/harness/architecture.md): 멀티모듈과 모듈형 모놀리스 구조, 6개 도메인 경계(공개 창구 방식), 내부 계층 구조, JPA 간접 참조 및 동시성 전략 원칙
- [api-error.md](docs/harness/api-error.md): REST 성공과 에러 응답(RFC 9457), 예외 계층, 페이지네이션, UTC 시간 표기 및 트랜잭션 경계 규칙
- [workflow.md](docs/harness/workflow.md): 계획 승인, 의존성 전수 대조, Gradle 검증과 정적 검사, 커밋 접두어 규칙
- [work-unit-guide.md](docs/harness/work-unit-guide.md): 전역 `work-unit-guide` 스킬에 덧붙이는 Tiggle 고유 보충 규칙(핸드오프 짝 맞춤, 백로그 연동, 소단계 검증 시점)
- [testing-tdd.md](docs/harness/testing-tdd.md): 실무 하이브리드 테스트 전략, TDD 진행 단위 규칙, `TODO` 빈칸 직접 작성 규칙, 프로젝트 선별 테스트 범위
- [code-style.md](docs/harness/code-style.md): Java 21과 Spring Boot 설계 기준, 주석과 로그 작성 규칙, 계층별 기준 파일, 정적 분석 위임 영역
- [handoff-guide.md](docs/harness/handoff-guide.md): 핸드오프 작성과 갱신, 200줄 크기 관리 규칙과 파일 네이밍 기준

## 작업 기록 경로

- `docs/handoff/`: 마일스톤 또는 이슈별 핸드오프 문서 (`handoff-m1-2.md`, `handoff-{이슈번호}.md`)
- `docs/work-units/`: 작업 단위별 구체적인 구현 내용, 변경 파일 및 설계 결정 기록 (마일스톤 단위 `m1-2.md` 또는 이슈 단위 `issue-{이슈번호}.md` 선택)
- `docs/test-scenarios/`: 마일스톤 단위로 구현 전에 합의하는 테스트 체크리스트 (예: `m0.md`, `m1-1.md`, `m1-2.md`)
- `docs/backlog.md`: 마일스톤 간 이월 과제, 후속 연동 및 성능 측정 항목 관리 백로그
- `docs/milestones/`: 개인 작업 기준으로 관리하는 마일스톤 명세 사본 문서
