# yonghwan (용환)

용환의 Tiggle 구현입니다. 기능 범위와 완료 조건은 [`docs/milestones/`](../docs/milestones/README.md)와 [`docs/feature-spec.md`](../docs/feature-spec.md)를 따릅니다.

## 권장 구성

회고에서 서로의 구현을 비교하기 쉽도록 아래 구성과 모듈 이름을 맞추는 것을 권합니다. M0에서 직접 만들어 주세요.

- `ticketing-core/`: 모듈형 모놀리스(`auth`, `organizer`, `reservation`, `payment`, `coupon`, `audit`)
- `mock-pg/`: 결제 대행사를 흉내 내는 서버(M3)
- `notification-service/`: M7에서 분리
- `search-indexer/`: M8
- `settlement-batch/`: M10
- `infra/`: Docker Compose, k3s 매니페스트, Terraform
- `docs/`: 자기 구현의 `adr/`, `runbook/`, `experiments/`

## 로컬 PostgreSQL 실행

`yonghwan/`에서 실행합니다. Java 21과 Docker 엔진이 필요합니다.

```powershell
Copy-Item .env.example .env
# .env의 POSTGRES_PASSWORD를 따옴표 없이 로컬 개발용 값으로 변경
docker compose --profile postgres up -d --wait
```

Compose는 `.env`를 자동으로 읽습니다. 아래 명령은 같은 값을 PowerShell 세션에 설정하고 앱을 시작합니다.
`POSTGRES_PASSWORD`를 포함한 값은 Docker Compose와 PowerShell에서 다르게 해석되지 않도록 따옴표 없이 작성합니다.

```powershell
Get-Content .env | Where-Object { $_ -match '^POSTGRES_[A-Z_]+=' } |
    ForEach-Object {
        $name, $value = $_ -split '=', 2
        Set-Item -LiteralPath "Env:$name" -Value $value
    }
.\gradlew.bat :ticketing-core:bootRun
```

앱이 시작된 뒤 별도 셸에서 V1의 적용 이력을 확인합니다. 같은 DB 볼륨에서 앱을 재시작한 뒤에도 V1 성공 행은 하나입니다.

```powershell
docker compose --profile postgres exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT version, description, success FROM flyway_schema_history;"'
.\gradlew.bat build
```

빌드의 통합 테스트는 Docker를 통해 별도 PostgreSQL 17 컨테이너를 띄웁니다. Redis와 Kafka는 필요할 때 각각 `--profile redis`, `--profile kafka`로 시작하거나 `--profile all`로 함께 시작할 수 있습니다. 로컬 서비스 종료는 `docker compose --profile all down`을 사용합니다.

## CI

[yonghwan CI](../.github/workflows/yonghwan.yml)는 용환 구현 폴더나 워크플로를 변경한 main 대상 PR과 main 푸시에서 Java 21로 Gradle 빌드와 테스트를 실행합니다.

## 진행 현황

이슈마다 `docs/handoff/issue-{번호}-handoff.md`를 이 폴더 안에 만들어 진행, 설계 결정, 검증 결과를 기록합니다. 작업 규칙은 [`AGENTS.md`](AGENTS.md)와 [`docs/harness/`](docs/harness/)를 따르고, 공용 하네스는 [`../docs/harness/README.md`](../docs/harness/README.md)를 참고합니다. 단계를 시작하거나 마치면 [`../docs/progress.md`](../docs/progress.md)의 자기 칸도 고쳐 주세요.
