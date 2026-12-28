#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
config="$(mktemp)"
trap 'rm -f "$config"' EXIT
APP_ENV_FILE="$root/apps/server/.env.example" docker compose \
  --env-file "$root/infra/.env.example" \
  -f "$root/infra/docker-compose.yml" -f "$root/infra/docker-compose.override.yml" \
  config --format json > "$config"

python3 - "$config" <<'PY'
import json, sys
from pathlib import Path

config = json.loads(Path(sys.argv[1]).read_text())
services = config["services"]
assert set(services) == {"app", "db", "redis"}
assert services["app"]["build"]["dockerfile"] == "Dockerfile.local"
assert Path(services["app"]["build"]["context"], "Dockerfile.local").is_file()
for service, target, volume in (
    ("app", "/app/data/uploads", "local_app_uploads"),
    ("db", "/var/lib/mysql", "local_db_data"),
    ("redis", "/data", "local_redis_data"),
):
    mounts = {item["target"]: item["source"] for item in services[service]["volumes"]}
    assert mounts[target] == volume, service
    assert config["volumes"][volume]["external"], volume
    assert config["volumes"][volume]["name"] == "sugang-helper-" + volume.replace("_", "-"), volume
PY
