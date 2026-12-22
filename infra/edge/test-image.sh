#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
image="$(docker compose -f compose.yml config --images)"
container=
cleanup() {
  if [ -n "$container" ]; then
    docker rm -fv "$container" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT
test "$(docker run --rm --network none --read-only --entrypoint node "$image" --version)" = v26.15.1
docker run --rm --network none --read-only --entrypoint nginx "$image" -v 2>&1 | grep -F 'openresty/1.31.9.1'
container="$(docker create --network none --volume /data --volume /etc/letsencrypt "$image")"
docker start "$container" >/dev/null
ready=false
for attempt in $(seq 1 60); do
  if docker exec "$container" node -e 'fetch("http://127.0.0.1:81/api/", {signal: AbortSignal.timeout(1500)}).then(r => process.exit(r.ok && r.headers.get("content-type")?.includes("application/json") ? 0 : 1)).catch(() => process.exit(1))' >/dev/null 2>&1; then
    ready=true
    break
  fi
  sleep 2
done
if [ "$ready" != true ]; then
  docker logs --tail 80 "$container" >&2
  exit 1
fi
docker exec "$container" nginx -t
echo 'Edge image runtime and isolated startup passed'
