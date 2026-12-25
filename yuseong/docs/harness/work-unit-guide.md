# 작업 단위 프로젝트 보충 규칙 (Work Unit Guide)

작업 단위의 분할 기준(이중 가드레일), `pending` 뼈대와 착수 시 필수 6개 항목 템플릿, 생명주기는 전역 스킬 `work-unit-guide`를 단일 원본으로 따릅니다. 이 문서는 Tiggle 백엔드(`yuseong/`)에만 적용되는 고유 보충 규칙을 정의합니다.

## 1. 핸드오프 문서와의 파일명 짝 맞춤

- **마일스톤 단위 (`docs/work-units/{마일스톤}.md`, 예: `m0.md`)**: `docs/handoff/handoff-{마일스톤}-{순번}.md`(예: `handoff-m0-1.md`)와 짝을 맞춥니다.
- **이슈 단위 (`docs/work-units/issue-{이슈번호}.md`, 예: `issue-12.md`)**: `docs/handoff/handoff-{이슈번호}.md`(예: `handoff-12.md`)와 짝을 맞춥니다.

## 2. `docs/backlog.md` 이월 과제 연동

- 마일스톤이나 이슈를 시작할 때 먼저 [docs/backlog.md](../backlog.md)에서 현재 단계나 조건에 해당하는 이월 과제가 있는지 확인해 작업 단위에 편입합니다.
- 이월 과제를 작업 단위에 편입할 때 상태를 `in_progress`로 바꾸고, 해당 단위를 완료할 때 `done`으로 갱신합니다.

## 3. 소단계(Step)별 검증과 문서 갱신 시점 분리

- **중간 소단계 완료 시**: `./gradlew spotlessApply`, `task lint`, 해당 소단계의 집중 테스트, `git diff --check` 통과를 기준으로 커밋 후보를 제안합니다. 문서 갱신은 `docs/test-scenarios/`의 완료 체크와(첫 소단계이면) `docs/work-units/`의 계획 및 `in_progress` 반영만 포함합니다.
- **마지막 소단계 완료 시**: 전체 테스트 스위트(`./gradlew check`) 실행 조건에 해당하면 전체 테스트를 검증하고, `docs/handoff/`의 완료 요약 압축과 `docs/work-units/`의 `done` 상태 동기화를 한 번에 수행합니다.
