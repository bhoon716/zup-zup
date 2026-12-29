#!/usr/bin/env bash
set -euo pipefail

readonly RELEASE_ROOT="/home/ubuntu/jbnu-sugang-helper"
readonly STAGING_ROOT="${RELEASE_ROOT}/.staging"
readonly RUNTIME_ENV="${RELEASE_ROOT}/.env"
readonly APP_ENV_FILE="${RELEASE_ROOT}/apps/server/.env"
readonly PRODUCTION_GOOGLE_REDIRECT_URI="https://www.zup-zup.com/api/login/oauth2/code/google"
readonly PRODUCTION_DISCORD_REDIRECT_URI="https://www.zup-zup.com/api/v1/users/discord/callback"

sha="${1:-}"
staging_dir="${2:-}"
stage="input"
compose_env=""
runtime_env=""
runtime_env_tmp=""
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

cleanup() {
  local rc=$?
  [ -z "${compose_env}" ] || rm -f -- "${compose_env}"
  [ -z "${runtime_env_tmp}" ] || rm -f -- "${runtime_env_tmp}"
  if [ "${rc}" -ne 0 ] && [ "${app_quiesced:-false}" = true ] && [ -f "${runtime_env}" ]; then
    docker compose --project-name sugang-helper \
      --env-file "${RUNTIME_ENV}" \
      --env-file "${runtime_env}" \
      -f "${RELEASE_ROOT}/docker-compose.yml" stop app >/dev/null 2>&1 || true
  fi
  [ -z "${runtime_env}" ] || rm -f -- "${runtime_env}"
  if [ -n "${staging_dir}" ] && [[ "${staging_dir}" =~ ^${STAGING_ROOT}/[0-9a-f]{40}$ ]]; then
    rm -rf -- "${staging_dir}" || true
  fi
  if [ "${rc}" -ne 0 ]; then
    echo "${stage} 단계에서 배포에 실패했습니다. 자동으로 롤백하지 않았으므로 복구 전에 앱과 마이그레이션 상태를 확인하세요." >&2
  fi
}
trap cleanup EXIT

if [[ ! "${sha}" =~ ^[0-9a-f]{40}$ ]]; then
  fail "릴리스 SHA는 소문자 16진수 40자리여야 합니다."
fi
if [[ ! "${staging_dir}" =~ ^${STAGING_ROOT}/[0-9a-f]{40}$ ]] \
  || [ "${staging_dir##*/}" != "${sha}" ]; then
  fail "스테이징 디렉터리가 허용 경로를 벗어났습니다."
fi
if [ ! -f "${RUNTIME_ENV}" ]; then
  fail "${RUNTIME_ENV} 파일이 없습니다. Ubuntu 실행 환경을 먼저 초기화하세요."
fi
if [ ! -f "${staging_dir}/docker-compose.yml" ] \
  || [ ! -f "${staging_dir}/application-prod.yml" ] \
  || [ ! -f "${staging_dir}/apps/server/.env" ] \
  || [ ! -d "${staging_dir}/src/main/resources/db/migration" ] \
  || [ ! -f "${staging_dir}/loki/loki-config.yaml" ] \
  || [ ! -f "${staging_dir}/alloy/config.alloy" ] \
  || [ ! -f "${staging_dir}/alloy/docker-log-proxy.conf" ] \
  || [ ! -f "${staging_dir}/alloy/docker-log-guard.js" ] \
  || [ ! -f "${staging_dir}/prometheus/prometheus.yml" ] \
  || [ ! -f "${staging_dir}/grafana/provisioning/datasources/datasource.yml" ] \
  || [ ! -f "${staging_dir}/scripts/test-observability-smoke.sh" ] \
  || [ ! -f "${staging_dir}/scripts/compose-observability-diagnostics.sh" ] \
  || [ ! -f "${staging_dir}/scripts/backup-server-export.sh" ] \
  || [ ! -f "${staging_dir}/scripts/backup-admin-audit.sh" ] \
  || [ ! -f "${staging_dir}/scripts/run-host-job.py" ] \
  || [ ! -f "${staging_dir}/scripts/check-storage-health.py" ] \
  || [ ! -f "${staging_dir}/scripts/backup-important-events.py" ] \
  || [ ! -d "${staging_dir}/systemd" ]; then
  fail "스테이징 릴리스에 필수 파일이 누락됐습니다."
fi
if [ -L "${staging_dir}" ] || find -P "${staging_dir}" -type l -print -quit | grep -q .; then
  fail "스테이징 릴리스에 심볼릭 링크가 포함되면 안 됩니다."
fi

command -v docker >/dev/null || fail "Ubuntu에 배포하려면 Docker가 필요합니다."
mkdir -p "${RELEASE_ROOT}"

read_env_value() {
  local key="$1"
  awk -F= -v wanted="${key}" '$1 == wanted { sub(/^[^=]*=/, ""); print; exit }' "${RUNTIME_ENV}"
}

alerting_enabled="$(read_env_value ALERTING_ENABLED)"
if [ -n "${alerting_enabled}" ] && [ "${alerting_enabled}" != true ] && [ "${alerting_enabled}" != false ]; then
  fail "ALERTING_ENABLED는 true 또는 false여야 합니다."
fi
if [ "${alerting_enabled}" = true ]; then
  if [ ! -f "${staging_dir}/docker-compose.alerting.yml" ] \
    || [ ! -f "${staging_dir}/alertmanager/alertmanager.yml" ] \
    || [ ! -f "${staging_dir}/alertmanager/operations.tmpl" ] \
    || [ ! -f "${staging_dir}/scripts/validate-alerting-config.sh" ] \
    || [ ! -f "${staging_dir}/scripts/validate-alerting-settings.py" ]; then
    fail "알림을 활성화한 릴리스에 필수 파일이 누락됐습니다."
  fi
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
if [[ "${flyway_image}" != *@sha256:* ]]; then
  fail "FLYWAY_IMAGE는 이미지 다이제스트로 고정해야 합니다."
fi

stage="staging-compose-validate"
compose_env="${RELEASE_ROOT}/.env.compose.${sha}.$$"
cat >"${compose_env}" <<EOF
APP_IMAGE_NAME=${app_image_name}
IMAGE_TAG=${sha}
APP_BUILD_CONTEXT=${staging_dir}
APP_ENV_FILE=${staging_dir}/apps/server/.env
APP_PROD_CONFIG_PATH=${staging_dir}/application-prod.yml
EOF
chmod 0600 "${compose_env}"
compose_stage=(docker compose --project-name sugang-helper --env-file "${RUNTIME_ENV}" --env-file "${compose_env}" -f "${staging_dir}/docker-compose.yml")
if [ "${alerting_enabled}" = true ]; then
  compose_stage+=(-f "${staging_dir}/docker-compose.alerting.yml")
fi
"${compose_stage[@]}" --profile migration --profile observability config >/dev/null \
  || fail "스테이징 Compose 설정을 검증하지 못했습니다."

stage="mysql-version-preflight"
mysql_contract="$("${compose_stage[@]}" config --format json | python3 -c '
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

stage="promote-runtime-files"
mkdir -p \
  "${RELEASE_ROOT}/apps/server" \
  "${RELEASE_ROOT}/src/main/resources/db" \
  "${RELEASE_ROOT}/loki" \
  "${RELEASE_ROOT}/alloy" \
  "${RELEASE_ROOT}/prometheus" \
  "${RELEASE_ROOT}/alertmanager" \
  "${RELEASE_ROOT}/grafana" \
  "${RELEASE_ROOT}/systemd" \
  "${RELEASE_ROOT}/scripts"
cp "${staging_dir}/docker-compose.yml" "${RELEASE_ROOT}/docker-compose.yml.tmp.$$"
mv -f "${RELEASE_ROOT}/docker-compose.yml.tmp.$$" "${RELEASE_ROOT}/docker-compose.yml"
if [ -f "${staging_dir}/docker-compose.alerting.yml" ]; then
  cp "${staging_dir}/docker-compose.alerting.yml" "${RELEASE_ROOT}/docker-compose.alerting.yml.tmp.$$"
  mv -f "${RELEASE_ROOT}/docker-compose.alerting.yml.tmp.$$" "${RELEASE_ROOT}/docker-compose.alerting.yml"
fi
cp "${staging_dir}/application-prod.yml" "${RELEASE_ROOT}/application-prod.yml.tmp.$$"
mv -f "${RELEASE_ROOT}/application-prod.yml.tmp.$$" "${RELEASE_ROOT}/application-prod.yml"
sync_directory "${staging_dir}/src/main/resources/db" "${RELEASE_ROOT}/src/main/resources/db"
sync_directory "${staging_dir}/loki" "${RELEASE_ROOT}/loki"
sync_directory "${staging_dir}/alloy" "${RELEASE_ROOT}/alloy"
sync_directory "${staging_dir}/prometheus" "${RELEASE_ROOT}/prometheus"
if [ -d "${staging_dir}/alertmanager" ]; then
  sync_directory "${staging_dir}/alertmanager" "${RELEASE_ROOT}/alertmanager"
fi
sync_directory "${staging_dir}/grafana" "${RELEASE_ROOT}/grafana"
sync_directory "${staging_dir}/systemd" "${RELEASE_ROOT}/systemd"
cp "${staging_dir}/scripts/test-observability-smoke.sh" "${RELEASE_ROOT}/scripts/test-observability-smoke.sh.tmp.$$"
chmod 0755 "${RELEASE_ROOT}/scripts/test-observability-smoke.sh.tmp.$$"
mv -f "${RELEASE_ROOT}/scripts/test-observability-smoke.sh.tmp.$$" "${RELEASE_ROOT}/scripts/test-observability-smoke.sh"
cp "${staging_dir}/scripts/compose-observability-diagnostics.sh" "${RELEASE_ROOT}/scripts/compose-observability-diagnostics.sh.tmp.$$"
chmod 0755 "${RELEASE_ROOT}/scripts/compose-observability-diagnostics.sh.tmp.$$"
mv -f "${RELEASE_ROOT}/scripts/compose-observability-diagnostics.sh.tmp.$$" "${RELEASE_ROOT}/scripts/compose-observability-diagnostics.sh"
for backup_script in backup-server-export.sh backup-admin-audit.sh run-host-job.py check-storage-health.py backup-important-events.py; do
  cp "${staging_dir}/scripts/${backup_script}" "${RELEASE_ROOT}/scripts/${backup_script}.tmp.$$"
  chmod 0755 "${RELEASE_ROOT}/scripts/${backup_script}.tmp.$$"
  mv -f "${RELEASE_ROOT}/scripts/${backup_script}.tmp.$$" "${RELEASE_ROOT}/scripts/${backup_script}"
done
for alert_script in test-alert-receiver.py validate-alerting-config.sh validate-alerting-settings.py; do
  if [ -f "${staging_dir}/scripts/${alert_script}" ]; then
    cp "${staging_dir}/scripts/${alert_script}" "${RELEASE_ROOT}/scripts/${alert_script}.tmp.$$"
    chmod 0755 "${RELEASE_ROOT}/scripts/${alert_script}.tmp.$$"
    mv -f "${RELEASE_ROOT}/scripts/${alert_script}.tmp.$$" "${RELEASE_ROOT}/scripts/${alert_script}"
  fi
done
cp "${staging_dir}/apps/server/.env" "${APP_ENV_FILE}.tmp.$$"
chmod 0600 "${APP_ENV_FILE}.tmp.$$"
mv -f "${APP_ENV_FILE}.tmp.$$" "${APP_ENV_FILE}"

runtime_env="${RELEASE_ROOT}/.compose-runtime.${sha}.$$"
runtime_env_tmp="${runtime_env}.tmp.$$"
cat >"${runtime_env_tmp}" <<EOF
APP_IMAGE_NAME=${app_image_name}
IMAGE_TAG=${sha}
APP_BUILD_CONTEXT=${RELEASE_ROOT}
APP_ENV_FILE=${APP_ENV_FILE}
APP_PROD_CONFIG_PATH=${RELEASE_ROOT}/application-prod.yml
EOF
chmod 0600 "${runtime_env_tmp}"
mv -f "${runtime_env_tmp}" "${runtime_env}"
runtime_env_tmp=""
compose=(docker compose --project-name sugang-helper --env-file "${RUNTIME_ENV}" --env-file "${runtime_env}" -f "${RELEASE_ROOT}/docker-compose.yml")
if [ "${alerting_enabled}" = true ]; then
  compose+=(-f "${RELEASE_ROOT}/docker-compose.alerting.yml")
fi
"${compose[@]}" --profile migration --profile observability config >/dev/null \
  || fail "실행 환경의 Compose 설정을 검증하지 못했습니다."

stage="observability-probe-tools"
"${compose[@]}" --profile observability run --rm --no-deps observability-probe-tools \
  || fail "모니터링 HTTP 점검을 준비하지 못했습니다."

stage="infra-start"
if [ "${alerting_enabled}" = true ]; then
  "${compose[@]}" --profile observability up -d --force-recreate --no-deps --wait --wait-timeout 180 alertmanager \
    || fail "Alertmanager를 시작하지 못했습니다."
fi
"${compose[@]}" --profile observability up -d --pull never --wait --wait-timeout 180 db \
  || fail "MySQL을 시작하지 못했습니다."
"${compose[@]}" --profile observability up -d --wait --wait-timeout 180 redis \
  || fail "Redis를 시작하지 못했습니다."
"${compose[@]}" --profile observability up -d --force-recreate --no-deps --wait --wait-timeout 180 loki prometheus docker-log-proxy \
  || fail "Loki, Prometheus 또는 Docker 로그 프록시를 시작하지 못했습니다."
"${compose[@]}" --profile observability up -d --force-recreate --no-deps --wait --wait-timeout 180 alloy grafana \
  || fail "Alloy 또는 Grafana를 시작하지 못했습니다."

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
"${compose[@]}" pull app || fail "앱 이미지를 내려받지 못했습니다."

stage="stop-app"
"${compose[@]}" stop app >/dev/null 2>&1 \
  || fail "앱을 중지하지 못했습니다. 마이그레이션을 시작하지 않았습니다."
app_container_ids="$("${compose[@]}" ps --all --quiet app)" \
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
"${compose[@]}" --profile migration run --rm --no-deps migrate migrate \
  || fail "Flyway 마이그레이션에 실패했습니다. 앱은 중지 상태입니다."

stage="app-start"
"${compose[@]}" up -d --no-deps --wait --wait-timeout 180 app \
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
