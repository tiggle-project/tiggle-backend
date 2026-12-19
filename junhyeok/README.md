# junhyeok (준혁)

준혁의 Tiggle 구현입니다. 기능 범위와 완료 조건은 [`docs/milestones/`](../docs/milestones/README.md)와 [`docs/feature-spec.md`](../docs/feature-spec.md)를 따릅니다.

## 권장 구성

회고에서 서로의 구현을 비교하기 쉽도록 아래 구성과 모듈 이름을 맞추는 것을 권합니다. M0에서 직접 만들어 주세요.

- `ticketing-core/`: 모듈형 모놀리스(`auth`, `organizer`, `reservation`, `payment`, `coupon`, `audit`)
- `mock-pg/`: 결제 대행사를 흉내 내는 서버(M3)
- `notification-service/`: M7에서 분리
- `search-indexer/`: M8
- `settlement-batch/`: M10
- `infra/`: Docker Compose, k3s 매니페스트, Terraform
- `docs/`: 자기 구현의 `adr/`, `runbook/`, `experiments/`

## 로컬 실행

`junhyeok/`에서 처음 실행할 때 `.env.example`을 `.env`로 복사하고 `POSTGRES_PASSWORD`를 채웁니다. 기존 PostgreSQL 볼륨을 재사용할 때는 해당 DB 사용자에 설정된 비밀번호를 입력합니다. 기존 비밀번호를 변경하려면 DB 사용자와 `.env`를 함께 갱신합니다.

```sh
(
  set -a
  . ./.env &&
    docker compose --profile all up -d --wait &&
    ./gradlew :ticketing-core:bootRun
)
```

앱을 시작한 뒤 `curl -fsS http://localhost:8080/actuator/health`에서 `UP`을 확인합니다. Kafka는 호스트에서 Kafka 배포본의 CLI로 앱과 같은 주소의 브로커에 연결되는지 별도로 확인합니다. `KAFKA_PORT`를 변경했거나 `KAFKA_BOOTSTRAP_SERVERS`를 지정했을 때도 같은 명령을 사용합니다.

```sh
(
  set -a
  . ./.env &&
    kafka-broker-api-versions.sh --bootstrap-server "${KAFKA_BOOTSTRAP_SERVERS:-localhost:${KAFKA_PORT:-19092}}"
)
```

## CI

GitHub Actions 워크플로는 저장소 루트의 `.github/workflows/`에만 배치할 수 있습니다. 자기 폴더만 빌드하도록 `paths: ['junhyeok/**']` 필터를 지정한 `junhyeok.yml`을 만들어 주세요.

## 진행 현황

이슈마다 `docs/handoff/issue-{번호}-handoff.md`를 이 폴더 안에 만들어 진행, 설계 결정, 검증 결과를 기록합니다. 작성 규칙은 [`docs/harness/README.md`](../docs/harness/README.md)를 따르고, 단계를 시작하거나 마치면 [`docs/progress.md`](../docs/progress.md)의 자기 칸도 고쳐 주세요.
