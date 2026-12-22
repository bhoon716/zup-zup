#!/usr/bin/env bash
set -Eeuo pipefail
cd "$(dirname "$0")"
name=sugang-helper-npm
project="sugang-helper-edge-$(date -u +%Y%m%d%H%M%S)"
backup="${name}-rollback-$(date -u +%Y%m%dT%H%M%SZ)"
state=/home/ubuntu/jbnu-sugang-helper/infra/npm
snapshot="$state-backup-$(date -u +%Y%m%dT%H%M%SZ).tgz"
docker compose -p "$project" -f compose.yml config -q
docker compose -p "$project" -f compose.yml build npm
bash test-image.sh
docker inspect "$name" >/dev/null
if docker container inspect "$backup" >/dev/null 2>&1; then
  echo "Rollback container already exists: $backup" >&2
  exit 1
fi
test -d "$state/data" && test -d "$state/letsencrypt"
sudo install -m 600 /dev/null "$snapshot"
trap 'docker start "$name" >/dev/null; exit 1' ERR HUP INT TERM
docker stop "$name"
restore_snapshot() {
  local restore failed
  restore="$(sudo mktemp -d "$state/.restore.XXXXXXXX")" || return 1
  failed="$(sudo mktemp -d "$state/.failed.XXXXXXXX")" || return 1
  sudo tar xzf "$snapshot" -C "$restore" || return 1
  sudo test -d "$restore/data" && sudo test -d "$restore/letsencrypt" || return 1
  sudo mv "$state/data" "$failed/data" || return 1
  sudo mv "$state/letsencrypt" "$failed/letsencrypt" || return 1
  sudo mv "$restore/data" "$state/data" || return 1
  sudo mv "$restore/letsencrypt" "$state/letsencrypt" || return 1
  sudo rmdir "$restore" || return 1
  echo "Failed deployment data preserved: $failed" >&2
}
rollback() {
  trap - ERR HUP INT TERM
  if ! docker container inspect "$backup" >/dev/null 2>&1; then
    docker start "$name" >/dev/null || echo "Cannot restart previous container: $name" >&2
    exit 1
  fi
  if docker container inspect "$name" >/dev/null 2>&1; then
    docker rm -f "$name" >/dev/null || { echo "Cannot stop candidate. Snapshot: $snapshot" >&2; exit 1; }
  fi
  restore_snapshot || { echo "Cannot restore data automatically. Snapshot: $snapshot, container: $backup" >&2; exit 1; }
  docker rename "$backup" "$name" && docker start "$name" || {
    echo "Cannot restart previous container. Snapshot: $snapshot" >&2
    exit 1
  }
  echo 'Deployment failed; previous container and data restored.' >&2
  exit 1
}
if ! sudo tar czf "$snapshot" -C "$state" data letsencrypt; then
  docker start "$name"
  exit 1
fi
sudo chmod 600 "$snapshot"
trap rollback ERR HUP INT TERM
docker rename "$name" "$backup"
docker compose -p "$project" -f compose.yml up -d --no-build --pull never
for attempt in $(seq 1 60); do
  if curl --max-time 3 --fail --silent http://127.0.0.1:81/api/ >/dev/null; then break; fi
  sleep 2
done
curl --max-time 3 --fail --silent http://127.0.0.1:81/api/ >/dev/null
test "$(docker inspect "$name" --format '{{(index (index .HostConfig.PortBindings "81/tcp") 0).HostIp}}')" = 127.0.0.1
docker exec "$name" nginx -t
curl --retry 12 --retry-delay 2 --retry-all-errors --max-time 5 --fail --silent --show-error \
  --resolve www.zup-zup.com:443:127.0.0.1 https://www.zup-zup.com/ >/dev/null
trap - ERR HUP INT TERM
echo "NPM admin is localhost-only. Preserved rollback container: $backup"
echo "Private data snapshot: $snapshot"
