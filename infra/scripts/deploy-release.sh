#!/usr/bin/env bash
set -euo pipefail

readonly RELEASE_ROOT="/home/ubuntu/jbnu-sugang-helper"
readonly STAGING_ROOT="${RELEASE_ROOT}/.staging"
readonly RUNTIME_ENV="${RELEASE_ROOT}/.env"
readonly PRODUCTION_GOOGLE_REDIRECT_URI="https://www.zup-zup.com/api/login/oauth2/code/google"
readonly PRODUCTION_DISCORD_REDIRECT_URI="https://www.zup-zup.com/api/v1/users/discord/callback"

sha="${1:-}"
staging_dir="${2:-}"
stage="input"
readonly scripts=(
  test-observability-smoke.sh compose-observability-diagnostics.sh
  backup-server-export.sh backup-admin-audit.sh run-host-job.py
  check-storage-health.py backup-important-events.py verify-monitoring-contract.py
)
readonly alert_scripts=(test-alert-receiver.py validate-alerting-config.sh validate-alerting-settings.py)
app_quiesced=false

fail() {
  echo "배포 실패 단계 ${stage}: $*" >&2
  exit 1
}

read_required_app_env_value() {
  local env_file="$1"
  local key="$2"
  local count
  local value
  count="$(awk -F= -v wanted="${key}" '$1 == wanted { count++ } END { print count + 0 }' "${env_file}")"
  if [ "${count}" -ne 1 ]; then
    fail "스테이징 apps/server/.env에 ${key}를 정확히 한 번 지정해야 합니다."
  fi
  value="$(awk -F= -v wanted="${key}" '$1 == wanted { sub(/^[^=]*=/, ""); print }' "${env_file}")"
  value="$(printf '%s' "${value%$'\r'}" | awk '{ sub(/^[[:space:]]+/, ""); sub(/[[:space:]]+$/, ""); print }')"
  if [[ "${value}" == \"*\" && "${value}" == *\" ]] \
    || [[ "${value}" == \'*\' && "${value}" == *\' ]]; then
    value="${value:1:${#value}-2}"
  fi
  if [ -z "${value}" ]; then
    fail "스테이징 apps/server/.env의 ${key}는 비워둘 수 없습니다."
  fi
  printf '%s' "${value}"
}

validate_app_env_file() {
  local env_file="$1"
  local discord_redirect_uri
  local google_redirect_uri
  if [ ! -f "${env_file}" ]; then
    fail "스테이징 apps/server/.env 파일이 없습니다."
  fi
  read_required_app_env_value "${env_file}" GOOGLE_CLIENT_ID >/dev/null
  read_required_app_env_value "${env_file}" GOOGLE_CLIENT_SECRET >/dev/null
  google_redirect_uri="$(read_required_app_env_value "${env_file}" GOOGLE_REDIRECT_URI)"
  if [ "${google_redirect_uri}" != "${PRODUCTION_GOOGLE_REDIRECT_URI}" ]; then
    fail "GOOGLE_REDIRECT_URI는 운영 브라우저 콜백 주소와 일치해야 합니다."
  fi
  read_required_app_env_value "${env_file}" DISCORD_CLIENT_ID >/dev/null
  read_required_app_env_value "${env_file}" DISCORD_CLIENT_SECRET >/dev/null
  discord_redirect_uri="$(read_required_app_env_value "${env_file}" DISCORD_REDIRECT_URI)"
  if [ "${discord_redirect_uri}" != "${PRODUCTION_DISCORD_REDIRECT_URI}" ]; then
    fail "DISCORD_REDIRECT_URI는 운영 브라우저 콜백 주소와 일치해야 합니다."
  fi
}

sync_directory() {
  local source_dir="$1"
  local destination_dir="$2"
  local parent_dir="${destination_dir%/*}"
  local destination_name="${destination_dir##*/}"
  local next_dir="${parent_dir}/.${destination_name}.next.$$"
  local backup_dir="${parent_dir}/.${destination_name}.previous.$$"

  rm -rf -- "${next_dir}" "${backup_dir}"
  if ! cp -a -- "${source_dir}" "${next_dir}"; then
    rm -rf -- "${next_dir}"
    return 1
  fi
  if ! mv -- "${destination_dir}" "${backup_dir}"; then
    rm -rf -- "${next_dir}"
    return 1
  fi
  if ! mv -- "${next_dir}" "${destination_dir}"; then
    mv -- "${backup_dir}" "${destination_dir}" || true
    rm -rf -- "${next_dir}"
    return 1
  fi
  rm -rf -- "${backup_dir}" || true
}

if [ "${sha}" = "--validate-app-env" ]; then
  stage="app-env-preflight"
  validate_app_env_file "${staging_dir}"
  exit 0
fi

compose_at() {
  local root="$1"
  shift
  local files=(-f "${root}/docker-compose.yml")
  if [ "${alerting_enabled}" = true ]; then
    files+=(-f "${root}/docker-compose.alerting.yml")
  fi
  APP_IMAGE_NAME="${app_image_name}" IMAGE_TAG="${sha}" \
    APP_BUILD_CONTEXT="${root}" APP_ENV_FILE="${root}/apps/server/.env" \
    APP_PROD_CONFIG_PATH="${root}/application-prod.yml" \
    docker compose --project-name sugang-helper --env-file "${RUNTIME_ENV}" "${files[@]}" "$@"
}

compose() {
  compose_at "${RELEASE_ROOT}" "$@"
}

cleanup() {
  local rc=$?
  if [ "${rc}" -ne 0 ] && [ "${app_quiesced}" = true ]; then
    compose stop app >/dev/null 2>&1 || true
  fi
  rm -rf -- "${staging_dir}" || true
  if [ "${rc}" -ne 0 ]; then
    echo "${stage} 단계에서 배포에 실패했습니다. 자동으로 롤백하지 않았으므로 복구 전에 앱과 마이그레이션 상태를 확인하세요." >&2
  fi
}

if [[ ! "${sha}" =~ ^[0-9a-f]{40}$ ]]; then
  fail "릴리스 SHA는 소문자 16진수 40자리여야 합니다."
fi
if [ "${staging_dir}" != "${STAGING_ROOT}/${sha}" ] || [ -L "${STAGING_ROOT}" ] || [ -L "${staging_dir}" ]; then
  fail "스테이징 디렉터리가 허용 경로를 벗어났습니다."
fi
trap cleanup EXIT

if [ ! -f "${RUNTIME_ENV}" ]; then
  fail "${RUNTIME_ENV} 파일이 없습니다. Ubuntu 실행 환경을 먼저 초기화하세요."
fi
if ! links="$(find -P "${staging_dir}" -type l -print -quit)" || [ -n "${links}" ]; then
  fail "스테이징 릴리스에 심볼릭 링크가 있거나 파일을 확인하지 못했습니다."
fi

require_files() {
  local file
  for file in "$@"; do
    [ -f "${staging_dir}/${file}" ] || fail "필수 파일이 누락됐습니다: ${file}"
  done
}

require_files docker-compose.yml application-prod.yml apps/server/.env \
  loki/loki-config.yaml alloy/config.alloy alloy/docker-log-proxy.conf alloy/docker-log-guard.js \
  prometheus/prometheus.yml prometheus/alertmanager-targets.json \
  prometheus/{alert-delivery,host-job,backup}-rules-disabled.yml \
  prometheus/rules/{alerts,availability-alerts,observability-reliability,resource-alerts}.yml \
  grafana/provisioning/datasources/datasource.yml "${scripts[@]/#/scripts/}"
[ -d "${staging_dir}/systemd" ] || fail "systemd 디렉터리가 없습니다."
migrations=("${staging_dir}"/src/main/resources/db/migration/V*__*.sql)
[ -f "${migrations[0]}" ] || fail "Flyway 마이그레이션 SQL 파일이 없습니다."

command -v docker >/dev/null || fail "Ubuntu에 배포하려면 Docker가 필요합니다."

read_env_value() {
  local key="$1"
  awk -F= -v wanted="${key}" '$1 == wanted { sub(/^[^=]*=/, ""); print; exit }' "${RUNTIME_ENV}"
}

alerting_enabled="$(read_env_value ALERTING_ENABLED)"
if [ -n "${alerting_enabled}" ] && [ "${alerting_enabled}" != true ] && [ "${alerting_enabled}" != false ]; then
  fail "ALERTING_ENABLED는 true 또는 false여야 합니다."
fi
if [ "${alerting_enabled}" = true ]; then
  require_files docker-compose.alerting.yml alertmanager/alertmanager.yml alertmanager/operations.tmpl \
    prometheus/rules/alert-delivery.yml scripts/validate-alerting-config.sh scripts/validate-alerting-settings.py
  stage="alerting-preflight"
  ALERTING_RELEASE_ROOT="${RELEASE_ROOT}" \
    ALERTMANAGER_IMAGE="$(read_env_value ALERTMANAGER_IMAGE)" \
    ALERTMANAGER_SLACK_WEBHOOK_FILE="$(read_env_value ALERTMANAGER_SLACK_WEBHOOK_FILE)" \
    PROMETHEUS_ALERTMANAGER_TARGETS_FILE="$(read_env_value PROMETHEUS_ALERTMANAGER_TARGETS_FILE)" \
    ALERTMANAGER_PORT_HOST="$(read_env_value ALERTMANAGER_PORT_HOST)" \
    bash "${staging_dir}/scripts/validate-alerting-config.sh" --static-only \
    || fail "활성화된 알림 설정을 검증하지 못했습니다."
fi

stage="app-env-preflight"
validate_app_env_file "${staging_dir}/apps/server/.env"

app_image_name="$(read_env_value APP_IMAGE_NAME)"
flyway_image="$(read_env_value FLYWAY_IMAGE)"
if [[ "${app_image_name}" != ghcr.io/* ]]; then
  fail "APP_IMAGE_NAME에는 GHCR 이미지 주소를 지정해야 합니다."
fi
if [[ ! "${flyway_image}" =~ ^[^[:space:]@]+@sha256:[0-9a-f]{64}$ ]]; then
  fail "FLYWAY_IMAGE는 이미지 다이제스트로 고정해야 합니다."
fi

monitor_backup=--no-backup
backup_rules_file="$(read_env_value PROMETHEUS_BACKUP_RULES_FILE)"
if [ -n "${backup_rules_file}" ] && [[ "${backup_rules_file}" != */backup-rules-disabled.yml ]]; then
  monitor_backup=--backup
fi
stage="monitoring-installation-preflight"
python3 "${staging_dir}/scripts/verify-monitoring-contract.py" preflight --release "${staging_dir}" "${monitor_backup}" \
  || fail "설치된 호스트 검사기와 타이머를 검증하지 못했습니다. 마이그레이션을 시작하지 않았습니다."

stage="staging-compose-validate"
compose_at "${staging_dir}" --profile migration --profile observability config >/dev/null \
  || fail "스테이징 Compose 설정을 검증하지 못했습니다."

stage="mysql-version-preflight"
mysql_contract="$(compose_at "${staging_dir}" config --format json | python3 -c '
import json, re, sys
config = json.load(sys.stdin)
db = config["services"]["db"]
mounts = [mount for mount in db["volumes"] if mount["target"] == "/var/lib/mysql"]
if len(mounts) != 1 or mounts[0]["type"] != "volume":
    raise SystemExit(1)
values = (db["container_name"], db["image"], config["volumes"][mounts[0]["source"]]["name"])
if not all(isinstance(value, str) and re.fullmatch(r"\S+", value) for value in values):
    raise SystemExit(1)
print(*values)
')" || fail "MySQL 구성 확인에 실패했습니다. 마이그레이션을 시작하지 않았습니다."
read -r mysql_name mysql_image mysql_volume <<< "${mysql_contract}"
docker info --format '{{.ServerVersion}}' >/dev/null \
  || fail "Docker 상태를 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
if ! docker image inspect "${mysql_image}" >/dev/null 2>&1; then
  docker pull "${mysql_image}" >/dev/null \
    || fail "대상 MySQL 이미지를 준비하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
fi
if docker container inspect "${mysql_name}" >/dev/null 2>&1; then
  mysql_running="$(docker container inspect --format '{{.State.Running}}' "${mysql_name}")" \
    || fail "MySQL 컨테이너 상태를 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
  [ "${mysql_running}" = true ] \
    || fail "MySQL 컨테이너가 실행 중이 아닙니다. 마이그레이션을 시작하지 않았습니다."
  mounted_volume="$(docker container inspect --format \
    '{{range .Mounts}}{{if eq .Destination "/var/lib/mysql"}}{{.Name}}{{end}}{{end}}' "${mysql_name}")" \
    || fail "MySQL 볼륨을 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
  [ "${mounted_volume}" = "${mysql_volume}" ] \
    || fail "MySQL 데이터 볼륨 변경은 별도 점검 시간에 진행해야 합니다. 마이그레이션을 시작하지 않았습니다."
  mysql_current="$(docker exec "${mysql_name}" sh -c \
    'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --protocol=socket -uroot --batch --skip-column-names -e "SELECT VERSION()"')" \
    || fail "실행 중인 MySQL 버전을 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
  [[ "${mysql_current}" =~ ^([0-9]+\.[0-9]+\.[0-9]+) ]] \
    || fail "실행 중인 MySQL 버전 형식이 올바르지 않습니다. 마이그레이션을 시작하지 않았습니다."
  current_version="${BASH_REMATCH[1]}"
  current_series="${current_version%.*}"
  mysql_target="$(docker run --rm --pull=never --network none --read-only --entrypoint mysqld \
    "${mysql_image}" --version)" \
    || fail "대상 MySQL 이미지 버전을 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
  [[ "${mysql_target}" =~ [[:space:]]Ver[[:space:]]([0-9]+\.[0-9]+\.[0-9]+) ]] \
    || fail "대상 MySQL 버전 형식이 올바르지 않습니다. 마이그레이션을 시작하지 않았습니다."
  target_version="${BASH_REMATCH[1]}"
  target_series="${target_version%.*}"
  [ "${current_series}" = "${target_series}" ] \
    || fail "MySQL ${current_series}에서 ${target_series} 전환은 별도 점검 시간에 진행해야 합니다. 마이그레이션을 시작하지 않았습니다."
  [ "${target_version##*.}" -ge "${current_version##*.}" ] \
    || fail "MySQL ${current_version}에서 ${target_version} 다운그레이드는 별도 복구 절차가 필요합니다. 마이그레이션을 시작하지 않았습니다."
elif docker volume inspect "${mysql_volume}" >/dev/null 2>&1; then
  fail "기존 MySQL 볼륨의 실행 컨테이너를 찾지 못했습니다. 마이그레이션을 시작하지 않았습니다."
else
  existing_mysql="$(docker ps --all --quiet \
    --filter label=com.docker.compose.project=sugang-helper \
    --filter label=com.docker.compose.service=db)" \
    || fail "기존 MySQL 컨테이너를 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
  [ -z "${existing_mysql}" ] \
    || fail "MySQL 이름과 볼륨 변경은 별도 점검 시간에 진행해야 합니다. 마이그레이션을 시작하지 않았습니다."
fi

install_file() {
  local target="${RELEASE_ROOT}/$1"
  local temporary
  temporary="$(mktemp "${target}.XXXXXX")"
  if ! install -m "$2" "${staging_dir}/$1" "${temporary}" || ! mv -f -- "${temporary}" "${target}"; then
    rm -f -- "${temporary}"
    fail "파일을 설치하지 못했습니다: $1"
  fi
}

stage="promote-runtime-files"
mkdir -p "${RELEASE_ROOT}/apps/server" "${RELEASE_ROOT}/scripts"
install_file docker-compose.yml 0644
install_file application-prod.yml 0644
if [ -f "${staging_dir}/docker-compose.alerting.yml" ]; then
  install_file docker-compose.alerting.yml 0644
fi
for directory in src/main/resources/db loki alloy prometheus grafana systemd alertmanager; do
  if [ "${directory}" = alertmanager ] && [ ! -d "${staging_dir}/alertmanager" ]; then
    continue
  fi
  mkdir -p "${RELEASE_ROOT}/${directory}"
  sync_directory "${staging_dir}/${directory}" "${RELEASE_ROOT}/${directory}"
done
for script in "${scripts[@]}"; do
  install_file "scripts/${script}" 0755
done
for script in "${alert_scripts[@]}"; do
  if [ -f "${staging_dir}/scripts/${script}" ]; then
    install_file "scripts/${script}" 0755
  fi
done
install_file apps/server/.env 0600

stage="runtime-compose-validate"
compose --profile migration --profile observability config >/dev/null \
  || fail "실행 환경의 Compose 설정을 검증하지 못했습니다."

stage="observability-probe-tools"
compose --profile observability run --rm --no-deps observability-probe-tools \
  || fail "모니터링 HTTP 점검을 준비하지 못했습니다."

stage="infra-start"
if [ "${alerting_enabled}" = true ]; then
  compose --profile observability up -d --force-recreate --no-deps --wait --wait-timeout 180 alertmanager \
    || fail "Alertmanager를 시작하지 못했습니다."
fi
compose --profile observability up -d --pull never --wait --wait-timeout 180 db \
  || fail "MySQL을 시작하지 못했습니다."
compose --profile observability up -d --wait --wait-timeout 180 redis \
  || fail "Redis를 시작하지 못했습니다."
compose --profile observability up -d --force-recreate --no-deps --wait --wait-timeout 180 loki prometheus docker-log-proxy \
  || fail "Loki, Prometheus 또는 Docker 로그 프록시를 시작하지 못했습니다."
compose --profile observability up -d --force-recreate --no-deps --wait --wait-timeout 180 alloy grafana \
  || fail "Alloy 또는 Grafana를 시작하지 못했습니다."

stage="monitoring-metrics-preflight"
prometheus_container="$(read_env_value PROMETHEUS_CONTAINER_NAME)"
[ -n "${prometheus_container}" ] || fail "Prometheus 컨테이너 이름 누락"
python3 "${RELEASE_ROOT}/scripts/verify-monitoring-contract.py" metrics --container "${prometheus_container}" "${monitor_backup}" \
  || fail "필수 관측 지표를 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."

stage="edge-network"
if ! docker inspect sugang-helper-npm >/dev/null 2>&1; then
  fail "기존 NPM 컨테이너 sugang-helper-npm을 찾을 수 없습니다."
fi
if ! docker network inspect sugang-helper-runtime \
  --format '{{range .Containers}}{{.Name}}{{"\n"}}{{end}}' | grep -Fxq sugang-helper-npm; then
  docker network connect sugang-helper-runtime sugang-helper-npm \
    || fail "NPM을 sugang-helper-runtime 네트워크에 연결하지 못했습니다."
fi

stage="app-image-pull"
compose pull app || fail "앱 이미지를 내려받지 못했습니다."

stage="stop-app"
compose stop app >/dev/null 2>&1 \
  || fail "앱을 중지하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
app_container_ids="$(compose ps --all --quiet app)" \
  || fail "앱 컨테이너를 조회하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
while IFS= read -r app_container_id; do
  [ -n "${app_container_id}" ] || continue
  if [[ ! "${app_container_id}" =~ ^[0-9a-f]{12,64}$ ]]; then
    fail "앱 컨테이너 조회 결과의 ID가 올바르지 않습니다. 마이그레이션을 시작하지 않았습니다."
  fi
  app_running="$(docker inspect --type container --format '{{.State.Running}}' "${app_container_id}")" \
    || fail "앱 상태를 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
  if [ "${app_running}" != false ]; then
    fail "앱 중지를 확인하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
  fi
done <<<"${app_container_ids}"
app_quiesced=true

stage="flyway-migrate"
compose --profile migration run --rm --no-deps migrate migrate \
  || fail "Flyway 마이그레이션에 실패했습니다. 앱은 중지 상태입니다."

stage="app-start"
compose up -d --no-deps --wait --wait-timeout 180 app \
  || fail "앱 컨테이너를 시작하지 못했습니다."

stage="readiness"
curl --fail --silent --show-error --max-time 10 \
  http://127.0.0.1:8081/actuator/health/readiness >/dev/null \
  || fail "앱의 준비 상태를 확인하지 못했습니다."

stage="observability-smoke"
grafana_port_host="$(read_env_value GRAFANA_PORT_HOST)"
[ -n "${grafana_port_host}" ] || grafana_port_host=3000
if ! GRAFANA_SMOKE_TOKEN_FILE="$(read_env_value GRAFANA_SMOKE_TOKEN_FILE)" \
  GRAFANA_ADMIN_USER="$(read_env_value GRAFANA_ADMIN_USER)" \
  GRAFANA_ADMIN_PASSWORD="$(read_env_value GRAFANA_ADMIN_PASSWORD)" \
  GRAFANA_CONTAINER_NAME="$(read_env_value GRAFANA_CONTAINER_NAME)" \
  RUNTIME_NETWORK_NAME="$(read_env_value RUNTIME_NETWORK_NAME)" \
  GRAFANA_URL="http://127.0.0.1:${grafana_port_host}" \
    "${RELEASE_ROOT}/scripts/test-observability-smoke.sh"; then
  echo "모니터링 점검에서 문제가 발견됐습니다. 배포는 유지됩니다." >&2
fi

stage="image-cleanup"
docker image prune -f >/dev/null 2>&1 || true

stage="complete"
echo "Ubuntu에 SSH로 ${sha} 배포를 완료했습니다."
