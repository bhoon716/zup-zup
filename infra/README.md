# 줍줍 Infra

이 디렉터리는 Vercel 프론트를 제외한 최소 운영 기반을 관리합니다. 현재 목표 런타임은 OCI A1 ARM64 한 대의 Docker Compose이며, 기본 서비스는 앱·MySQL·Redis 세 개입니다.

## 구성 원칙

| 구성 | 정책 |
| --- | --- |
| 앱 | `linux/arm64` commit SHA 이미지. 로컬에서는 Compose build, 운영에서는 GHCR pull |
| MySQL | Docker가 관리하는 `sugang-helper-db-data` named volume. OCI 인스턴스 로컬 백업 script가 logical dump를 주기적으로 저장 |
| Redis | Redis 세션·CSRF 상태를 AOF와 named volume에 보존. host port와 host-loss backup은 제공하지 않음 |
| 공개 edge | OCI에 이미 설치된 Nginx Proxy Manager(NPM)가 80/443, TLS, upstream proxy를 담당. 저장소와 앱 CD는 NPM 상태를 관리하지 않음 |
| 관측 | 앱 Actuator metrics는 Prometheus, 로그는 Loki + Grafana Alloy + Grafana를 `observability` profile로 운영. host exporter·cAdvisor·Alertmanager는 넣지 않음 |

배포 순서는 [운영 배포 문서](../docs/operations/deployment.md)를 참고합니다.

## 로컬 실행

처음 한 번만 예시 환경을 복사하고 실제 로컬 비밀값을 입력합니다. 예시 파일이나 실제 비밀값은 commit하지 않습니다.

```bash
cd infra
cp .env.example .env
cp ../apps/server/.env.example ../apps/server/.env
# infra/.env와 apps/server/.env의 placeholder를 로컬 값으로 채운다.

cd infra
docker volume create sugang-helper-local-db-data
docker volume create sugang-helper-local-redis-data
docker volume create sugang-helper-local-app-uploads
docker network inspect sugang-helper-runtime >/dev/null 2>&1 || \
  docker network create --driver bridge --internal --opt com.docker.network.driver.mtu=1500 sugang-helper-runtime
docker compose up -d --build
```

`docker-compose.override.yml`은 Compose가 자동으로 읽습니다. 따라서 로컬 기본 실행에서 `-f`나 별도 profile을 지정할 필요가 없습니다. 기본 실행 서비스는 `app`, `db`, `redis`뿐이며 공개 edge와 관측 컨테이너는 시작되지 않습니다. 운영 배포는 `observability` profile을 함께 실행해 Prometheus, Loki, Alloy, Grafana를 유지합니다.
로컬 override는 `Dockerfile.local`에서 Gradle build까지 수행하므로 위 명령 하나로 앱 이미지가 생성됩니다. 운영/CI는 사전 생성한 `bootJar`를 사용하는 `Dockerfile`을 그대로 사용합니다.
기존 `infra` 프로젝트로 만든 `sugang-helper-app/mysql/redis` 컨테이너가 남아 있으면 첫 전환 때만 해당 컨테이너를 재생성해야 합니다. `docker rm -f sugang-helper-app sugang-helper-mysql sugang-helper-redis`는 컨테이너만 제거하며 named volume 데이터는 삭제하지 않습니다.

앱은 DB·Redis 전용 내부망과 외부 provider 호출·localhost 포트 공개를 위한 egress망에 함께 붙고, DB·Redis는 내부망에만 붙습니다.

DB migration은 앱 시작과 분리된 one-shot profile입니다.

```bash
# 새 로컬 DB의 첫 실행: migration을 적용한 뒤 history를 검증한다.
docker compose --profile migration run --rm migrate migrate
docker compose --profile migration run --rm migrate validate
```

## 로그 검색

운영 Compose는 `observability` profile에서 Prometheus, Loki, Grafana Alloy, Grafana를 실행합니다. Prometheus는 앱의 `/actuator/prometheus`와 관측 도구의 자체 지표를 수집합니다. Alloy는 전용 내부망의 Docker 로그 프록시로 `sugang-helper` 컨테이너를 검색하고 로그를 Loki로 전송합니다. 프록시는 컨테이너·네트워크 목록, 버전, ping, 로그 읽기 요청만 허용합니다. Grafana는 `127.0.0.1:3000`에 공개합니다. 배포 후 관측 상태 확인과 재기동은 `scripts/compose-observability-diagnostics.sh`를 사용합니다.

```bash
cd /home/ubuntu/jbnu-sugang-helper
./scripts/compose-observability-diagnostics.sh start
ssh -L 3000:127.0.0.1:3000 ubuntu@<api-host>
```

운영 배포는 앱 readiness 뒤에 `scripts/test-observability-smoke.sh`를 best-effort로 실행한다. 이 검증은 Prometheus의 앱 target `up=1`, Grafana Prometheus/Loki datasource health와 proxy query, 그리고 고유 Docker JSON marker의 Alloy→Loki round-trip을 확인한다. 실패하면 CD에 경고를 남기되 ready 상태의 앱은 계속 서비스한다. 수동 재기동에서 probe volume을 삭제했다면 먼저 `./scripts/compose-observability-diagnostics.sh probe`를 실행한다.

운영 `.env`의 `GRAFANA_SMOKE_TOKEN_FILE`에는 배포 사용자가 읽을 수 있는 Grafana Viewer 토큰 파일의 절대 경로를 지정한다. 토큰 파일 권한은 `0600`으로 설정하고 토큰 자체는 `.env`나 저장소에 넣지 않는다. 점검은 루프백 Grafana API에만 이 토큰을 전송한다.

현재 Loki는 호스트 filesystem에 30일 retention으로 저장합니다. 일반 진단 로그의 영구 보관을 뜻하지 않습니다. 중요한 관리자 감사 기록은 기본 자동 삭제를 중지하고 [최소 감사 아카이브·복구 절차](../docs/operations/important-record-retention.md)로 분리했습니다. 외부 저장소·자동 실행의 실제 운영 반영은 별도 확인해야 합니다.

앱과 분리된 [경보 판정 규칙](prometheus/rules/alerts.yml)을 제공합니다. Grafana 대시보드는 웹 화면에서 관리합니다. 저장소는 대시보드를 자동 등록하지 않으며, Prometheus·Loki 데이터소스 연결만 관리합니다. 아직 Alertmanager/외부 수신처를 연결하지 않았으므로 실제 장애 알림 수신이나 호스트 전체 장애 감시를 보장하지 않습니다. [읽기 전용 호스트 디스크/inode 점검](../docs/operations/host-storage-health.md)은 준비했으며 실제 서버 실행·주기 등록·알림 연결은 별도 운영 단계입니다.

이미 migration history가 있는 DB를 배포할 때는 운영 runbook대로 `validate` 성공 후 `migrate`를 실행합니다. `docker compose up` 자체는 DB schema를 자동 변경하지 않습니다.

로컬 Redis도 `sugang-helper-local-redis-data` named volume과 AOF를 사용하므로 컨테이너를 재생성해도 인증 상태가 유지됩니다. 로컬 volume은 external이므로 `docker compose down --volumes`로 삭제되지 않습니다. 테스트·초기화 목적으로 삭제할 때는 컨테이너를 내린 뒤 `docker volume rm sugang-helper-local-db-data sugang-helper-local-redis-data sugang-helper-local-app-uploads`처럼 대상을 명시해야 합니다. MySQL은 `sugang-helper-local-db-data` named volume을 사용합니다.

## Compose 계약 검증

실제 컨테이너를 띄우지 않고 ARM64/포트/healthcheck/권한/로그/volume 계약을 확인할 수 있습니다.

```bash
./scripts/test-runtime-contract.sh
./scripts/test-observability-contract.sh
./scripts/test-local-compose.sh
./scripts/test-redis-auth-state-recovery.sh
./scripts/verify-compose-policy.sh docker-compose.yml
./scripts/verify-log-policy.sh
```

기본 Compose config가 실패하면 비어 있는 secret을 임의로 넣지 말고 `.env`와 `apps/server/.env`의 누락 변수를 먼저 확인합니다.

## OCI bootstrap 요약

운영 호스트에서는 다음을 runbook 순서로 수행합니다.

1. ARM64 OCI A1, reserved public IP, DuckDNS `<API_HOST>`를 준비한다.
2. 80/443과 key-only SSH 22만 방화벽에서 열고 root/password SSH와 forwarding을 막는다.
3. Docker named volume은 Compose가 생성·관리한다. 다음 script는 MySQL volume이 아닌 Loki·Alloy·Prometheus·Grafana host 디렉터리를 준비하므로 최초 bootstrap 때 root로 실행한다.

   ```bash
   sudo bash scripts/prepare-app-host-directories.sh
   ```

4. Docker/Compose와 OCI 기본 `ubuntu` 사용자를 준비하고 `ubuntu`를 Docker 그룹에 추가한다. release root는 `/home/ubuntu/jbnu-sugang-helper`, 배포별 임시 staging은 `/home/ubuntu/jbnu-sugang-helper/.staging/<SHA>`를 사용하므로 별도 `/opt` 권한 bootstrap이나 영구 staging root가 필요 없다. Compose runtime 값은 release root `.env`, 앱 secret은 `apps/server/.env`에 둔다. 상세 명령은 [배포 runbook](../docs/operations/deployment.md)을 따른다. GHCR 인증은 Actions의 단기 `GITHUB_TOKEN`을 배포 시에만 사용하며 서버에 read-only token 파일을 보관하지 않는다.
5. 기존 NPM이 80/443에서 TLS를 종료하고 새 `sugang-helper-runtime` network에 연결되어 앱·Grafana upstream을 찾는지 확인한다. 필요하면 최초 연결 때 `docker network connect sugang-helper-runtime sugang-helper-npm`을 실행한다. NPM 설정·인증서는 저장소나 앱 CD에서 수정하지 않는다.
6. DuckDNS hostname과 OCI reserved IP가 일치하는지 확인한다.
7. `curl https://<API_HOST>/health`와 외부 uptime provider로 공개 dependency-aware readiness endpoint를 확인한다.

공개 `/health`는 내부 actuator readiness(`DB·Redis`)를 민감정보 없이 반영하며, 의존성 장애 시 HTTP 503과 `status=DOWN`을 반환한다. 프로세스 생존만 확인해야 하는 경우에는 외부에 노출하지 않은 management port의 `http://127.0.0.1:8081/actuator/health/liveness`를 사용하고, 배포·Compose healthcheck와 Prometheus는 `http://127.0.0.1:8081/actuator/health/readiness`를 사용한다.

세부적인 staging 전송, Flyway migrate, 수동 SHA 재배포, cutover, 서버 교체 절차는 runbook을 그대로 따른다. 배포 script는 Ubuntu SSH로 직접 실행하며 `/usr/local/sbin` wrapper나 sudoers 파일은 사용하지 않는다.

## 외부 uptime monitor

`https://<API_HOST>/health`를 60초마다 확인하고 2회 연속 실패와 복구를 이메일로 알리도록 provider를 설정합니다. 이 경로는 DB·Redis를 포함한 dependency-aware readiness이며, 장애 시 HTTP 503/`status=DOWN`을 반환합니다. 응답에는 secret이나 DB 오류 세부정보를 넣지 않습니다. provider token·수신 주소는 저장소가 아닌 provider secret에 보관합니다. 검증 체크리스트는 [`uptime/README.md`](./uptime/README.md)에 있습니다.

호스트에서 실제 응답과 민감 정보 노출 여부를 확인하려면 다음을 실행합니다.

```bash
API_HOST=<api-duckdns-fqdn> bash scripts/test-uptime-contract.sh
```

## 파일과 비밀값

- `.env`, `secrets/`, host certificate/private key는 저장소에 커밋하지 않습니다.
- 현재 운영은 기존 MySQL `root` 계정을 앱과 one-shot migration이 함께 사용합니다. 따라서 `DB_ROOT_PASSWORD`는 DB, 앱, migration에 전달되며 별도 runtime/migrator 계정은 만들지 않습니다. 이 선택은 1인 운영의 단순성을 높이는 대신 앱이 schema 변경 권한까지 갖는 보안 trade-off를 수용합니다.
- `/home/ubuntu/jbnu-sugang-helper/backup-db-local.sh`는 OCI 서버에 직접 설치하는 파일이다. 매주 월요일 04:00(`Asia/Seoul`)에 systemd timer가 앱·DB를 중지하지 않고 MySQL logical dump를 `/home/ubuntu/jbnu-sugang-helper/backups/mysql`에 gzip/checksum과 함께 저장한다. 이 백업은 같은 OCI 인스턴스에 있으므로 host loss 보호가 아니다. `DB_BACKUP_*` 계정은 새 runtime contract에 추가하지 않는다.
- 기존 NPM 상태·인증서는 서버에 남아 있는 공개 edge 운영 상태이며 저장소에 포함하지 않습니다. Prometheus 설정은 앱/관측 구성요소 및 host job textfile 지표와 경보 판정을 포함합니다. [호스트 timer](../docs/operations/host-job-automation.md)와 [opt-in Alertmanager](alertmanager/README.md)는 로컬 준비이며 실제 설치·수신처 연결은 하지 않았습니다. cAdvisor는 추가하지 않았습니다. Loki/Alloy/Grafana 설정은 production Compose의 `observability` profile에서 참조합니다. 대시보드는 Grafana UI에서 관리합니다.

## 관련 문서

- [백업 복원 절차](../docs/operations/restore-readiness.md)

세션 전환 후 운영 Compose는 `SERVER_SERVLET_SESSION_COOKIE_SECURE=true`, 로컬 HTTP override는 `false`를 명시한다. 운영 환경은 실행하거나 변경하지 않았으며 [인증 전환 계약](../docs/redis-session-migration.md)을 먼저 확인한다.

## 배포

DB·Redis의 준비 상태를 확인한 뒤 앱만 중지하고, 실제 중지 확인 → Flyway migration → 새 앱 시작 순서로 배포한다.

## MySQL 8.4 전환

일반 CD는 실행 중인 MySQL과 대상 이미지의 버전 계열 또는 데이터 볼륨이 다르면 중단한다. 기존 볼륨 없이 시작하는 최초 설치는 허용한다. MySQL 8.0에서 8.4로 전환할 때는 [지원 경로](https://dev.mysql.com/doc/refman/8.4/en/upgrade-paths.html)를 확인하고 아래 절차를 승인된 점검 시간에 수행한다.

1. CD와 모든 쓰기 작업을 일시 중지한다. 최신 전체 백업과 외부 사본의 복원 가능 여부, 새 볼륨을 위한 디스크 여유 공간을 확인한다.
2. 실행 중인 DB 버전과 볼륨을 기록한다. 대상은 공식 MySQL 8.4 이미지의 검증한 다이제스트로 지정한다.

```bash
set -Eeuo pipefail
set +x
umask 077
DB_CONTAINER=sugang-helper-mysql
APP_CONTAINER=sugang-helper-app
: "${MYSQL_IMAGE:?공식 mysql@sha256 다이제스트를 지정하세요}"
[[ "$MYSQL_IMAGE" =~ ^mysql@sha256:[a-f0-9]{64}$ ]]
docker pull "$MYSQL_IMAGE"
TARGET_VERSION="$(docker run --rm --network none --read-only --entrypoint mysqld "$MYSQL_IMAGE" --version)"
[[ "$TARGET_VERSION" =~ [[:space:]]Ver[[:space:]]8\.4\.[0-9]+ ]]
mysql_query() {
  docker exec "$1" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --protocol=socket -uroot --batch --skip-column-names -e "$1"' sh "$2"
}
OLD_VERSION="$(mysql_query "$DB_CONTAINER" 'SELECT VERSION()')"
[[ "$OLD_VERSION" == 8.0.* ]]
OLD_VOLUME="$(docker container inspect --format '{{range .Mounts}}{{if eq .Destination "/var/lib/mysql"}}{{.Name}}{{end}}{{end}}' "$DB_CONTAINER")"
OLD_IMAGE="$(docker container inspect --format '{{.Image}}' "$DB_CONTAINER")"
test -n "$OLD_VOLUME"
ROLLBACK_IMAGE="sugang-helper-mysql:rollback-$(date -u +%Y%m%dT%H%M%SZ)"
docker tag "$OLD_IMAGE" "$ROLLBACK_IMAGE"
```

3. 앱과 다른 쓰기 작업이 모두 멈췄는지 확인한 뒤 최종 논리 백업을 만든다. 아래 명령은 `sugang_helper` 데이터베이스를 대상으로 한다. 다른 업무 데이터베이스나 별도 계정·권한이 있으면 전환 전에 별도로 보존한다.

```bash
docker stop "$APP_CONTAINER"
test "$(docker container inspect --format '{{.State.Running}}' "$APP_CONTAINER")" = false
mkdir -p backups
BACKUP_DIR="$(mktemp -d "$PWD/backups/mysql-upgrade.XXXXXXXX")"
cp .env "$BACKUP_DIR/runtime.env"
chmod 600 "$BACKUP_DIR/runtime.env"
DUMP="$BACKUP_DIR/sugang_helper.sql.gz"
docker exec "$DB_CONTAINER" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump --single-transaction --set-gtid-purged=OFF --no-tablespaces --routines --events --triggers -uroot sugang_helper' | gzip > "$DUMP"
gzip -t "$DUMP"
sha256sum "$DUMP" > "$DUMP.sha256"
sha256sum -c "$DUMP.sha256"
```

4. 새 볼륨에 격리된 8.4를 만들고 복원한다. 기존 볼륨은 그대로 보존한다.

```bash
NEW_CONTAINER="sugang-helper-mysql-upgrade-$(date -u +%Y%m%dT%H%M%SZ)"
NEW_VOLUME="${OLD_VOLUME}-84-$(date -u +%Y%m%dT%H%M%SZ)"
if docker container inspect "$NEW_CONTAINER" >/dev/null 2>&1 || docker volume inspect "$NEW_VOLUME" >/dev/null 2>&1; then
  exit 1
fi
docker volume create --label com.docker.compose.project=sugang-helper --label com.docker.compose.volume=db_data "$NEW_VOLUME"
MYSQL_ROOT_PASSWORD="$(docker exec "$DB_CONTAINER" sh -c 'printf %s "$MYSQL_ROOT_PASSWORD"')"
test -n "$MYSQL_ROOT_PASSWORD"
export MYSQL_ROOT_PASSWORD
docker run -d --network none --name "$NEW_CONTAINER" --mount "type=volume,source=$NEW_VOLUME,target=/var/lib/mysql" -e MYSQL_ROOT_PASSWORD -e MYSQL_DATABASE=sugang_helper "$MYSQL_IMAGE" --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci --binlog-expire-logs-seconds=172800
unset MYSQL_ROOT_PASSWORD
```

대상에서 `SELECT VERSION()`이 8.4이고 준비가 끝난 뒤 아래를 실행한다. 버전, 스키마, Flyway 이력과 주요 테이블 행 수를 원본과 대조한다.

```bash
for attempt in $(seq 1 120); do
  if mysql_query "$NEW_CONTAINER" 'SELECT 1' >/dev/null 2>&1; then break; fi
  sleep 1
done
NEW_VERSION="$(mysql_query "$NEW_CONTAINER" 'SELECT VERSION()')"
[[ "$NEW_VERSION" == 8.4.* ]]
gzip -dc "$DUMP" | docker exec -i "$NEW_CONTAINER" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql --protocol=socket -uroot sugang_helper'
CHECK_SQL='SELECT COUNT(*) FROM sugang_helper.flyway_schema_history; SELECT COUNT(*) FROM sugang_helper.users'
OLD_COUNTS="$(mysql_query "$DB_CONTAINER" "$CHECK_SQL")"
NEW_COUNTS="$(mysql_query "$NEW_CONTAINER" "$CHECK_SQL")"
test -n "$OLD_COUNTS"
test "$OLD_COUNTS" = "$NEW_COUNTS"
```

5. 점검 결과가 일치하면 임시 컨테이너를 중지·제거한다. 앱의 외부 쓰기를 차단한 상태에서 기존 DB 컨테이너를 중지·제거하고 운영 `.env`의 `DB_IMAGE`와 `DB_VOLUME_NAME`을 각각 `MYSQL_IMAGE`와 `NEW_VOLUME` 값으로 변경한다. 데이터 볼륨은 삭제하지 않는다.

```bash
docker stop "$NEW_CONTAINER"
docker container rm "$NEW_CONTAINER"
docker stop "$DB_CONTAINER"
docker container rm "$DB_CONTAINER"
```

설정 변경 후 운영 릴리스 디렉터리에서 DB만 시작하고 Flyway를 검증한다. 검증에 실패하면 앱을 시작하지 않는다.

```bash
export APP_BUILD_CONTEXT="$PWD"
export APP_ENV_FILE="$PWD/apps/server/.env"
export APP_PROD_CONFIG_PATH="$PWD/application-prod.yml"
docker compose -p sugang-helper --env-file .env -f docker-compose.yml up -d --no-deps --wait --wait-timeout 180 db
docker compose -p sugang-helper --env-file .env -f docker-compose.yml --profile migration run --rm --no-deps migrate validate
```

앱을 시작해 readiness와 핵심 조회를 확인한 뒤 외부 쓰기를 재개한다. 쓰기를 재개하기 전 복구가 필요하면 새 볼륨을 보존하고 DB 컨테이너를 중지·제거한 뒤 `DB_IMAGE`를 `ROLLBACK_IMAGE`, `DB_VOLUME_NAME`을 `OLD_VOLUME`으로 되돌려 DB를 시작한다. 기존 버전과 Flyway 검증 후 앱을 시작한다. 쓰기 재개 이후에는 새 데이터 보존과 대조가 필요하다.
