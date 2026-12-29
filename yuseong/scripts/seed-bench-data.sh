#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
ENV_FILE="${PROJECT_ROOT}/.env"

usage() {
  cat <<'EOF'
사용법: ./scripts/seed-bench-data.sh --distribution <HOT|SPREAD> [옵션]

필수 옵션:
  --distribution <HOT|SPREAD>  좌석 상태 분포를 지정합니다 (HOT 또는 SPREAD).

선택 옵션:
  --buyers <N>                 생성할 구매자 수를 지정합니다 (양의 정수).
  --seats <N>                  생성할 총 좌석 수를 지정합니다 (양의 정수).
  --hot-seats <N>              HOT 분포에서 가용 상태로 남길 좌석 수를 지정합니다 (양의 정수).
  --output-file <PATH>         시딩 결과를 JSON 매니페스트 파일로 저장할 경로를 지정합니다.
  --dry-run                    실제 실행 없이 검증된 환경 변수와 실행 명령만 출력합니다.
  -h, --help                   이 도움말을 출력합니다.
EOF
}

require_value() {
  local option="$1"
  local value="${2-}"
  if [[ -z "${value}" ]]; then
    echo "오류: ${option} 옵션에 값이 필요합니다." >&2
    usage >&2
    exit 1
  fi
}

require_positive_integer() {
  local option="$1"
  local value="$2"
  if [[ ! "${value}" =~ ^[1-9][0-9]*$ ]]; then
    echo "오류: ${option} 옵션은 1 이상의 정수여야 합니다. 입력값=${value}" >&2
    exit 1
  fi
}

resolve_absolute_path() {
  local input_path="$1"
  local combined
  if [[ "${input_path}" == /* ]]; then
    combined="${input_path}"
  else
    combined="${PWD}/${input_path}"
  fi

  local -a raw_parts=()
  local -a resolved_parts=()
  local IFS='/'
  read -r -a raw_parts <<< "${combined}"
  local part
  for part in "${raw_parts[@]}"; do
    if [[ -z "${part}" || "${part}" == "." ]]; then
      continue
    elif [[ "${part}" == ".." ]]; then
      if (( ${#resolved_parts[@]} > 0 )); then
        unset 'resolved_parts[${#resolved_parts[@]}-1]'
      fi
    else
      resolved_parts+=("${part}")
    fi
  done

  if (( ${#resolved_parts[@]} == 0 )); then
    printf '/\n'
  else
    local joined
    joined="$(IFS='/'; printf '%s' "${resolved_parts[*]}")"
    printf '/%s\n' "${joined}"
  fi
}

DISTRIBUTION=""
BUYERS=""
SEATS=""
HOT_SEATS=""
OUTPUT_FILE=""
DRY_RUN="false"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --distribution)
      require_value "$1" "${2-}"
      DISTRIBUTION="$2"
      shift 2
      ;;
    --buyers)
      require_value "$1" "${2-}"
      require_positive_integer "$1" "$2"
      BUYERS="$2"
      shift 2
      ;;
    --seats)
      require_value "$1" "${2-}"
      require_positive_integer "$1" "$2"
      SEATS="$2"
      shift 2
      ;;
    --hot-seats)
      require_value "$1" "${2-}"
      require_positive_integer "$1" "$2"
      HOT_SEATS="$2"
      shift 2
      ;;
    --output-file)
      require_value "$1" "${2-}"
      OUTPUT_FILE="$2"
      shift 2
      ;;
    --dry-run)
      DRY_RUN="true"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "오류: 알 수 없는 옵션입니다. option=$1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

if [[ -z "${DISTRIBUTION}" ]]; then
  echo "오류: --distribution 옵션은 필수입니다." >&2
  usage >&2
  exit 1
fi

if [[ "${DISTRIBUTION}" != "HOT" && "${DISTRIBUTION}" != "SPREAD" ]]; then
  echo "오류: --distribution 값은 HOT 또는 SPREAD여야 합니다. 입력값=${DISTRIBUTION}" >&2
  exit 1
fi

if [[ "${DRY_RUN}" == "false" && -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

ENV_ARGS=(
  "SPRING_PROFILES_ACTIVE=bench-seed"
  "TIGGLE_BENCH_SEED_AUTO_RUN=true"
  "TIGGLE_BENCH_SEED_DISTRIBUTION=${DISTRIBUTION}"
)

if [[ -n "${BUYERS}" ]]; then
  ENV_ARGS+=("TIGGLE_BENCH_SEED_BUYER_COUNT=${BUYERS}")
fi

if [[ -n "${SEATS}" ]]; then
  ENV_ARGS+=("TIGGLE_BENCH_SEED_TOTAL_SEATS=${SEATS}")
fi

if [[ -n "${HOT_SEATS}" ]]; then
  ENV_ARGS+=("TIGGLE_BENCH_SEED_HOT_AVAILABLE_SEATS=${HOT_SEATS}")
fi

if [[ -n "${OUTPUT_FILE}" ]]; then
  OUTPUT_FILE="$(resolve_absolute_path "${OUTPUT_FILE}")"
  ENV_ARGS+=("TIGGLE_BENCH_SEED_OUTPUT_FILE=${OUTPUT_FILE}")
fi

CMD=("./gradlew" ":ticketing-core:bootRun" "--no-daemon")

if [[ "${DRY_RUN}" == "true" ]]; then
  printf 'DRY_RUN:'
  for entry in "${ENV_ARGS[@]}"; do
    printf ' %s' "${entry}"
  done
  printf ' %s\n' "${CMD[*]}"
  exit 0
fi

cd "${PROJECT_ROOT}"
env "${ENV_ARGS[@]}" "${CMD[@]}"
