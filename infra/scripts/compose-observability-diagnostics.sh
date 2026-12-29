#!/usr/bin/env bash
set -euo pipefail

readonly RELEASE_ROOT="/home/ubuntu/jbnu-sugang-helper"
readonly RUNTIME_ENV="${RELEASE_ROOT}/.env"
readonly COMPOSE_FILE="${RELEASE_ROOT}/docker-compose.yml"

fail() {
  echo "모니터링 진단에 실패했습니다: $*" >&2
  exit 1
}

operation="${1:-}"
[ -n "${operation}" ] || fail "ps, logs, probe, start 중 하나를 지정해야 합니다."
shift
case "${operation}" in
  ps|logs)
    ;;
  probe|start)
    [ "$#" -eq 0 ] || fail "${operation} 명령에는 추가 인수를 지정할 수 없습니다."
    ;;
  *)
    fail "지원하지 않는 명령입니다: ${operation}"
    ;;
esac

[ -f "${RUNTIME_ENV}" ] || fail "실행 환경 설정 파일이 없습니다: ${RUNTIME_ENV}"
[ -f "${COMPOSE_FILE}" ] || fail "실행 환경의 Compose 파일이 없습니다: ${COMPOSE_FILE}"
command -v docker >/dev/null || fail "Docker가 필요합니다."

export APP_BUILD_CONTEXT="${RELEASE_ROOT}"
export APP_ENV_FILE="${RELEASE_ROOT}/apps/server/.env"
export APP_PROD_CONFIG_PATH="${RELEASE_ROOT}/application-prod.yml"

compose=(
  docker compose
  --project-name sugang-helper
  --env-file "${RUNTIME_ENV}"
  -f "${COMPOSE_FILE}"
  --profile observability
)

case "${operation}" in
  ps)
    "${compose[@]}" ps --all "$@"
    ;;
  logs)
    "${compose[@]}" logs "$@"
    ;;
  probe)
    "${compose[@]}" run --rm --no-deps observability-probe-tools
    ;;
  start)
    "${compose[@]}" up -d --wait --wait-timeout 180 loki alloy prometheus grafana
    ;;
esac
