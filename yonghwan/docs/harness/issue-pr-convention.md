# 용환 이슈·PR 규칙

## 기준 문서

- 공용 작업 단위와 핸드오프: [`../../../docs/harness/personal_convention/handoff_convention.md`](../../../docs/harness/personal_convention/handoff_convention.md)
- 공용 이슈·PR 형식: [`../../../docs/harness/project_code_convention/issue_pr_convention.md`](../../../docs/harness/project_code_convention/issue_pr_convention.md)
- 실제 PR 양식: [`../../../.github/pull_request_template.md`](../../../.github/pull_request_template.md)
- 테스트·TDD 판단: [`testing-convention.md`](testing-convention.md)

## 이슈

- 제목은 해결할 동작을 한국어로 씁니다. 예: `좌석 조회 API 구현`
- 본문에는 문제, 목표 동작, 범위 밖 항목, 완료 조건을 적습니다.
- 작업 단위가 여러 개면 독립적으로 검증 가능한 동작 기준으로 나눕니다.
- 이슈가 없는 M0 작업은 핸드오프에 이슈 없음과 진행 근거를 기록합니다.
- 이슈 초기에 기능 규모와 위험을 판단해 TDD 적용 여부와 범위를 정하고, 그 판단을 이슈나 핸드오프에 기록합니다.

## PR

- PR 제목은 한국어로 쓰고 변경 목적을 짧게 적습니다. 예: `기능: 좌석 조회 API 추가`
- 저장소의 PR 템플릿 섹션을 삭제하거나 순서를 바꾸지 않습니다.
- 설명에는 기존 동작과 변경 후 동작을 함께 적습니다.
- 주요 변경 사항은 동작별 소제목으로 나누고, API·설정·스키마 영향을 구분합니다.
- 고민한 선택지와 이유에는 선택하지 않은 대안과 선택 근거를 적습니다.
- 테스트 결과에는 실행한 명령을 그대로 적고 통과·실패·미실행을 구분합니다.
- PR에는 TDD 적용 여부와 적용하지 않은 경우의 대체 검증을 리뷰어가 알 수 있게 적습니다.
- 원격 CI 결과는 로컬 결과와 구분해 기록합니다.
- 리뷰 시 참고사항에는 우선 확인할 파일, 범위 밖 항목, 미검증 위험을 적습니다.

## 제출 전 확인

```bash
cd yonghwan
bash ./gradlew build --no-daemon --stacktrace
cd ..
git diff --check
```

- 기존 사용자 변경을 포함해 diff를 확인합니다.
- 비밀값과 로컬 `.env`가 포함되지 않았는지 확인합니다.
- 작업 단위가 끝나면 개인 핸드오프와 `docs/progress.md`를 갱신합니다.
