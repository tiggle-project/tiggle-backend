#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
ENV_FILE="${PROJECT_ROOT}/.env"
DEFAULT_SQL_FILE="${PROJECT_ROOT}/scripts/sql/check-reservation-invariants.sql"

usage() {
  cat <<'EOF'
사용법: ./scripts/check-invariants.sh [옵션]

예약과 좌석의 3종 불변식 위반 건수를 단일 원본 SQL로 검사합니다.
위반이 1건 이상 발견되면 종료 코드 1을 반환합니다.

선택 옵션:
  --sql-file <PATH>  실행할 불변식 검사 SQL 파일의 경로를 지정합니다.
  --host <HOST>      PostgreSQL 호스트를 지정합니다 (기본값: POSTGRES_HOST 또는 127.0.0.1).
  --port <PORT>      PostgreSQL 포트를 지정합니다 (기본값: POSTGRES_PORT 또는 5432).
  --db <DB>          PostgreSQL 데이터베이스 이름을 지정합니다 (기본값: POSTGRES_DB 또는 tiggle).
  --user <USER>      PostgreSQL 사용자 이름을 지정합니다 (기본값: POSTGRES_USER 또는 tiggle).
  --dry-run          실제 DB에 접속하지 않고 검증된 SQL 경로와 실행 명령만 출력합니다.
  -h, --help         이 도움말을 출력합니다.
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

SQL_FILE="${DEFAULT_SQL_FILE}"
CLI_HOST=""
CLI_PORT=""
CLI_DB=""
CLI_USER=""
DRY_RUN="false"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --sql-file)
      require_value "$1" "${2-}"
      SQL_FILE="$(resolve_absolute_path "$2")"
      shift 2
      ;;
    --host)
      require_value "$1" "${2-}"
      CLI_HOST="$2"
      shift 2
      ;;
    --port)
      require_value "$1" "${2-}"
      require_positive_integer "$1" "$2"
      CLI_PORT="$2"
      shift 2
      ;;
    --db)
      require_value "$1" "${2-}"
      CLI_DB="$2"
      shift 2
      ;;
    --user)
      require_value "$1" "${2-}"
      CLI_USER="$2"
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

if [[ ! -f "${SQL_FILE}" ]]; then
  echo "오류: 불변식 검사 SQL 파일을 찾을 수 없습니다. sqlFile=${SQL_FILE}" >&2
  exit 1
fi

if [[ "${DRY_RUN}" == "false" && -f "${ENV_FILE}" ]]; then
  set -a
  # shellcheck disable=SC1090
  source "${ENV_FILE}"
  set +a
fi

DB_HOST="${CLI_HOST:-${POSTGRES_HOST:-127.0.0.1}}"
DB_PORT="${CLI_PORT:-${POSTGRES_PORT:-5432}}"
DB_NAME="${CLI_DB:-${POSTGRES_DB:-tiggle}}"
DB_USER="${CLI_USER:-${POSTGRES_USER:-tiggle}}"

if command -v psql >/dev/null 2>&1; then
  EXEC_MODE="psql"
  CMD=(
    "psql"
    "-X"
    "-h" "${DB_HOST}"
    "-p" "${DB_PORT}"
    "-U" "${DB_USER}"
    "-d" "${DB_NAME}"
    "-v" "ON_ERROR_STOP=1"
    "-At"
    "-F" $'\t'
    "-f" "${SQL_FILE}"
  )
else
  if [[ -n "${CLI_HOST}" || -n "${CLI_PORT}" ]]; then
    echo "오류: 호스트에 psql이 없어 docker compose로 실행하므로 --host와 --port 옵션을 함께 사용할 수 없습니다." >&2
    exit 1
  fi
  EXEC_MODE="docker-compose"
  CMD=(
    "docker" "compose"
    "--profile" "postgres"
    "exec" "-T" "postgres"
    "psql"
    "-X"
    "-U" "${DB_USER}"
    "-d" "${DB_NAME}"
    "-v" "ON_ERROR_STOP=1"
    "-At"
    "-F" $'\t'
  )
fi

if [[ "${DRY_RUN}" == "true" ]]; then
  if [[ "${EXEC_MODE}" == "docker-compose" ]]; then
    printf 'DRY_RUN: SQL_FILE=%s EXEC_MODE=%s CMD=%s < %s\n' "${SQL_FILE}" "${EXEC_MODE}" "${CMD[*]}" "${SQL_FILE}"
  else
    printf 'DRY_RUN: SQL_FILE=%s EXEC_MODE=%s CMD=%s\n' "${SQL_FILE}" "${EXEC_MODE}" "${CMD[*]}"
  fi
  exit 0
fi

if [[ "${EXEC_MODE}" == "psql" ]]; then
  QUERY_OUTPUT="$(PGPASSWORD="${PGPASSWORD:-${POSTGRES_PASSWORD:-}}" "${CMD[@]}")"
else
  cd "${PROJECT_ROOT}"
  QUERY_OUTPUT="$("${CMD[@]}" < "${SQL_FILE}")"
fi

ROW_COUNT=0
TOTAL_VIOLATIONS=0

while IFS=$'\t' read -r invariant_name violation_count; do
  if [[ -z "${invariant_name}" ]]; then
    continue
  fi
  if [[ ! "${violation_count}" =~ ^[0-9]+$ ]]; then
    echo "오류: 불변식 검사 결과를 해석할 수 없습니다. invariant=${invariant_name} raw=${violation_count}" >&2
    exit 1
  fi

  ROW_COUNT=$((ROW_COUNT + 1))
  if (( violation_count > 0 )); then
    echo "[FAIL] invariant=${invariant_name} violations=${violation_count}" >&2
    TOTAL_VIOLATIONS=$((TOTAL_VIOLATIONS + violation_count))
  else
    echo "[OK] invariant=${invariant_name} violations=0"
  fi
done <<< "${QUERY_OUTPUT}"

if (( ROW_COUNT == 0 )); then
  echo "오류: 불변식 검사 결과가 비어 있습니다. sqlFile=${SQL_FILE}" >&2
  exit 1
fi

if (( TOTAL_VIOLATIONS > 0 )); then
  echo "불변식 검사에 실패했습니다. checked=${ROW_COUNT} totalViolations=${TOTAL_VIOLATIONS}" >&2
  exit 1
fi

echo "모든 불변식 검사를 통과했습니다. checked=${ROW_COUNT} totalViolations=0"
