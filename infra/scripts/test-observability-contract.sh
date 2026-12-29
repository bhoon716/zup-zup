#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
compose_file="${repo_root}/infra/docker-compose.yml"
compose_env="${repo_root}/infra/.env.example"
temporary_dir="$(mktemp -d)"
compose_json="${temporary_dir}/compose.json"
images_file="${temporary_dir}/images"

cleanup() {
  rm -rf -- "${temporary_dir}"
}
trap cleanup EXIT

APP_ENV_FILE="${repo_root}/apps/server/.env.example" \
  docker compose \
    --env-file "${compose_env}" \
    -f "${compose_file}" \
    --profile observability \
    config --format json >"${compose_json}"

ALERTMANAGER_IMAGE="prom/alertmanager@sha256:39d8bb3966c694a124428a3a88fbcffd40bd069129ecd47c059f8a3f17c55f3b" \
  ALERTMANAGER_SLACK_WEBHOOK_FILE="${temporary_dir}/webhook-fixture" \
  PROMETHEUS_BACKUP_RULES_FILE="${repo_root}/infra/prometheus/rules/backup-alerts.yml" \
  APP_ENV_FILE="${repo_root}/apps/server/.env.example" \
  docker compose \
    --env-file "${compose_env}" \
    -f "${compose_file}" \
    --profile observability \
    -f "${repo_root}/infra/docker-compose.alerting.yml" \
    config --format json >"${temporary_dir}/enabled-compose.json"

python3 - "${compose_json}" "${repo_root}" "${images_file}" "${temporary_dir}/enabled-compose.json" <<'PY'
import json
import re
import sys
from pathlib import Path

compose_path = Path(sys.argv[1])
repo_root = Path(sys.argv[2])
images_path = Path(sys.argv[3])
enabled_compose = json.loads(Path(sys.argv[4]).read_text(encoding="utf-8"))
compose = json.loads(compose_path.read_text(encoding="utf-8"))
services = compose.get("services", {})

required_services = {
    "loki",
    "alloy",
    "docker-log-proxy",
    "prometheus",
    "grafana",
    "observability-probe-tools",
}
missing = required_services - set(services)
if missing:
    raise SystemExit(f"missing observability services: {sorted(missing)}")

for name in required_services:
    image = str(services[name].get("image", ""))
    if "@sha256:" not in image:
        raise SystemExit(f"{name} image must be digest pinned")
    if not services[name].get("healthcheck") and name != "observability-probe-tools":
        raise SystemExit(f"{name} must define a healthcheck")

for name in ("loki", "alloy", "docker-log-proxy", "prometheus"):
    if services[name].get("ports"):
        raise SystemExit(f"{name} must not publish a host port")

grafana_ports = services["grafana"].get("ports", [])
if len(grafana_ports) != 1 or str(grafana_ports[0].get("host_ip")) != "127.0.0.1":
    raise SystemExit("Grafana must publish exactly one localhost-only port")

grafana_environment = services["grafana"].get("environment", {})
assert grafana_environment["GF_SECURITY_COOKIE_SECURE"] == "true"

alloy_mounts = {str(item.get("target")): item for item in services["alloy"].get("volumes", [])}
if "/var/run/docker.sock" in alloy_mounts:
    raise SystemExit("Alloy must not mount the Docker socket")
if alloy_mounts.get("/var/lib/sugang-helper-host-jobs", {}).get("read_only") is not True:
    raise SystemExit("Alloy host job state must be mounted read-only")
proxy = services["docker-log-proxy"]
proxy_mounts = {str(item.get("target")): item for item in proxy.get("volumes", [])}
if proxy_mounts.get("/var/run/docker.sock", {}).get("read_only") is not True:
    raise SystemExit("Only the log proxy should mount the Docker socket")
if set(proxy.get("networks", {})) != {"sugang-helper-docker-logs"}:
    raise SystemExit("The log proxy must be isolated from the shared runtime network")
if not compose["networks"]["sugang-helper-docker-logs"].get("internal"):
    raise SystemExit("The Docker log network must be internal")
if services["alloy"]["depends_on"].get("docker-log-proxy", {}).get("condition") != "service_healthy":
    raise SystemExit("Alloy must wait for the Docker log proxy")

runtime_network = compose.get("networks", {}).get("sugang-helper-runtime", {})
if not runtime_network.get("internal"):
    raise SystemExit("observability services must use the internal runtime network")

prometheus_mounts = {
    item["target"]: item for item in services["prometheus"].get("volumes", [])
}
host_job_rules = prometheus_mounts.get("/etc/prometheus/rules/host-alerts.yml", {})
disabled_rules = repo_root / "infra/prometheus/host-job-rules-disabled.yml"
if host_job_rules.get("source") != str(disabled_rules) or not host_job_rules.get("read_only"):
    raise SystemExit("Host job rules must be disabled until the host jobs are activated")
if disabled_rules.read_text(encoding="utf-8").strip() != "groups: []":
    raise SystemExit("Disabled host job rules must be empty")
backup_mount = "/etc/prometheus/rules/backup-alerts.yml"
backup_disabled = repo_root / "infra/prometheus/backup-rules-disabled.yml"
backup_rules = prometheus_mounts.get(backup_mount, {})
if backup_rules.get("source") != str(backup_disabled) or not backup_rules.get("read_only"):
    raise SystemExit("Backup rules must be disabled until the backup monitor is verified")
if backup_disabled.read_text(encoding="utf-8").strip() != "groups: []":
    raise SystemExit("Disabled backup rules must be empty")
enabled_mounts = {item["target"]: item for item in enabled_compose["services"]["prometheus"]["volumes"]}
enabled_backup_rules = enabled_mounts.get(backup_mount, {})
if enabled_backup_rules.get("source") != str(repo_root / "infra/prometheus/rules/backup-alerts.yml") or not enabled_backup_rules.get("read_only"):
    raise SystemExit("Backup rules must support a durable read-only override")
delivery_mount = "/etc/prometheus/rules/alert-delivery.yml"
delivery_disabled = repo_root / "infra/prometheus/alert-delivery-rules-disabled.yml"
for mounts, source in ((prometheus_mounts, delivery_disabled),
                       (enabled_mounts, repo_root / "infra/prometheus/rules/alert-delivery.yml")):
    item = mounts.get(delivery_mount, {})
    if item.get("source") != str(source) or not item.get("read_only"):
        raise SystemExit("Alert delivery rules must follow the existing Alertmanager overlay")
if delivery_disabled.read_text(encoding="utf-8").strip() != "groups: []":
    raise SystemExit("Disabled delivery rules must be empty")
template_target = "/etc/alertmanager/operations.tmpl"
template_source = repo_root / "infra/alertmanager/operations.tmpl"
alertmanager_mounts = {item["target"]: item for item in enabled_compose["services"]["alertmanager"]["volumes"]}
if alertmanager_mounts.get(template_target, {}).get("source") != str(template_source) or not alertmanager_mounts.get(template_target, {}).get("read_only"):
    raise SystemExit("Alertmanager message template must be mounted read-only")
template = template_source.read_text(encoding="utf-8")
for path in [*(repo_root / "infra/prometheus/rules").glob("*.yml"), repo_root / "infra/prometheus/mac-backup-alerts.yml"]:
    for part in re.split(r"(?=^      - (?:alert|record):)", path.read_text(encoding="utf-8"), flags=re.M):
        match = re.match(r"      - alert: (\w+)", part)
        if not match:
            continue
        name = match.group(1)
        if not all(re.search(r"^          " + field + r":", part, re.M) for field in ("summary", "observed_value", "threshold", "description", "first_action")):
            raise SystemExit(f"Alert message metadata missing: {name}")
        if len(re.findall(r"(?<![A-Za-z0-9])" + name + r"(?![A-Za-z0-9])", template)) < 2:
            raise SystemExit(f"Alert message name not registered: {name}")
if services["alloy"].get("user") != "0:0":
    raise SystemExit("Alloy must be able to read root-owned 0750 host job state")

alloy = (repo_root / "infra/alloy/config.alloy").read_text(encoding="utf-8")
discovery = alloy.split('discovery.docker "containers" {', 1)[1].split('discovery.relabel', 1)[0]
docker_source = alloy.split('loki.source.docker "containers" {', 1)[1].split('loki.process "docker"', 1)[0]
if 'refresh_interval = "5s"' not in discovery or 'refresh_interval = "30m"' not in docker_source:
    raise SystemExit("Docker discovery cadence and streaming timeout must be independent")
for required in (
    'regex  = "__meta_docker_container_id|container|service|job"',
    'action = "labelkeep"',
    'older_than = "720h"',
    'drop_counter_reason = "outside_loki_retention"',
):
    if required not in alloy:
        raise SystemExit(f"Alloy cursor/retention contract missing: {required}")

if prometheus_mounts.get("/etc/prometheus/rules", {}).get("read_only") is not True:
    raise SystemExit("Prometheus rules must be mounted read-only")
grafana_mounts = {str(item.get("target")): item for item in services["grafana"].get("volumes", [])}
if grafana_mounts.get("/etc/grafana/provisioning/datasources", {}).get("read_only") is not True:
    raise SystemExit("Grafana datasources must be mounted read-only")
if grafana_mounts.get("/var/lib/grafana", {}).get("source") != "grafana_data":
    raise SystemExit("Grafana must retain persistent UI data")
images_path.write_text(
    "\n".join(
        str(services[name]["image"])
        for name in ("alloy", "loki", "prometheus")
    ) + "\n",
    encoding="utf-8",
)
PY

alloy_image="$(sed -n '1p' "${images_file}")"
loki_image="$(sed -n '2p' "${images_file}")"
prometheus_image="$(sed -n '3p' "${images_file}")"

docker run --rm \
  -v "${repo_root}/infra/alloy/config.alloy:/etc/alloy/config.alloy:ro" \
  "${alloy_image}" validate /etc/alloy/config.alloy

docker run --rm \
  -v "${repo_root}/infra/loki/loki-config.yaml:/etc/loki/local-config.yaml:ro" \
  "${loki_image}" \
  -config.file=/etc/loki/local-config.yaml -verify-config=true

docker run --rm \
  --entrypoint /bin/promtool \
  -v "${repo_root}/infra/prometheus:/etc/prometheus:ro" \
  -v "${repo_root}/infra/prometheus/host-job-rules-disabled.yml:/etc/prometheus/rules/host-alerts.yml:ro" \
  -v "${repo_root}/infra/prometheus/backup-rules-disabled.yml:/etc/prometheus/rules/backup-alerts.yml:ro" \
  -v "${repo_root}/infra/prometheus/alert-delivery-rules-disabled.yml:/etc/prometheus/rules/alert-delivery.yml:ro" \
  "${prometheus_image}" check config /etc/prometheus/prometheus.yml

docker run --rm \
  --entrypoint /bin/promtool \
  -v "${repo_root}/infra/prometheus:/etc/prometheus:ro" \
  --workdir /etc/prometheus \
  "${prometheus_image}" test rules tests/alerts.test.yml tests/resource-alerts.test.yml tests/host-alerts.test.yml tests/availability-alerts.test.yml tests/backup-alerts.test.yml tests/observability-reliability.test.yml tests/mac-backup-alerts.test.yml

echo "observability config validation passed"
