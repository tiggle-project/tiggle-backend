# AGENTS.md

이 문서는 `yonghwan/` 개인 구현에서 AI 코딩 에이전트와 협업할 때 가장 먼저 읽는 진입점입니다. 저장소 공용 규칙보다 이 폴더의 전용 규칙을 우선 적용하되, 공용 명세와 마일스톤 완료 조건은 그대로 따릅니다.

## 문서 우선순위

문서가 충돌하면 다음 순서로 판단합니다.

1. 이 문서
2. [`docs/harness/`](docs/harness/)의 용환 전용 규칙
3. 현재 코드·테스트·설정
4. [`docs/handoff/`](docs/handoff/)의 현재 핸드오프
5. 저장소 공용 규칙과 마일스톤 문서

공용 작업 단위·핸드오프 규칙은 [`../docs/harness/`](../docs/harness/)를 링크해 따릅니다.

## 세션 시작

1. `git status --short --branch`와 `git log -5 --oneline`으로 브랜치와 기존 변경을 확인합니다.
2. [`docs/handoff/`](docs/handoff/)의 현재 핸드오프를 읽습니다.
3. 구현 전에 해당 작업의 [`docs/harness/`](docs/harness/) 규칙과 [`../docs/milestones/`](../docs/milestones/) 완료 조건을 확인합니다.

## 작업 원칙

- 기본 작업 범위는 `yonghwan/`입니다. 사용자가 직접 지정하지 않는 한 `yonghwan/` 밖의 파일과 폴더는 생성·수정·삭제하지 않습니다.
- 단, 용환의 단계 시작·완료를 기록하기 위한 루트 `docs/progress.md`의 용환 칸과 갱신일은 수정할 수 있습니다.
- 루트 경로의 공용 파일이나 다른 팀원 폴더를 변경해야 한다고 판단되면 먼저 대상과 이유를 사용자에게 확인받습니다.
- 작업 단위 계획을 먼저 공유하고 승인받은 뒤 파일을 수정합니다.
- 한 채팅에서는 독립적으로 검증할 수 있는 작업 단위 하나만 진행합니다.
- 사용자의 기존 변경을 보존하고, 실행하지 않은 검증을 통과했다고 기록하지 않습니다.
- 코드나 설정을 설명할 때 해당 파일 경로를 함께 명시하고, 필요하면 관련 코드 블록이나 줄의 위치도 덧붙입니다.
- 커밋·푸시는 사용자가 요청한 경우에만 수행합니다.
- 작업 단위가 끝나면 변경 목적에 맞는 추천 커밋명과 필요 시 커밋 분리안을 보고합니다.
- Gradle 명령은 `yonghwan/`에서 실행하고, macOS·Linux에서는 `bash ./gradlew ...`를 사용합니다.
- 비밀값은 `.env`에만 두고 `.env.example`, 로그, 문서, 커밋에 기록하지 않습니다.

## 전용 규칙 지도

- [`docs/harness/code-style.md`](docs/harness/code-style.md): Java, Spring Boot, Gradle, 테스트 코드 스타일
- [`docs/harness/testing-convention.md`](docs/harness/testing-convention.md): 기능 규모에 따른 테스트와 TDD 적용 판단
- [`docs/harness/git-convention.md`](docs/harness/git-convention.md): 브랜치와 한국어 커밋 메시지 규칙
- [`docs/harness/issue-pr-convention.md`](docs/harness/issue-pr-convention.md): 이슈·PR 작성과 검증 기록 규칙
- [`../docs/harness/personal_convention/handoff_convention.md`](../docs/harness/personal_convention/handoff_convention.md): 핸드오프와 작업 단위 설계
- [`../docs/harness/personal_convention/work_scope_convention.md`](../docs/harness/personal_convention/work_scope_convention.md): 작업 진행·검증·보고

## 기록 위치

- 개인 핸드오프: [`docs/handoff/`](docs/handoff/)
- 팀 진행 현황: [`../docs/progress.md`](../docs/progress.md)
- 마일스톤 완료 조건: [`../docs/milestones/`](../docs/milestones/)
- 기능 명세: [`../docs/feature-spec.md`](../docs/feature-spec.md)
