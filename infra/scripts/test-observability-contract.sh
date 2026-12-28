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

python3 - "${compose_json}" "${repo_root}" "${images_file}" <<'PY'
import json
import re
import sys
from pathlib import Path

compose_path = Path(sys.argv[1])
repo_root = Path(sys.argv[2])
images_path = Path(sys.argv[3])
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
grafana_domain_settings = {
    "GF_SERVER_DOMAIN": "grafana.zup-zup.com",
    "GF_SERVER_ROOT_URL": "https://grafana.zup-zup.com/",
    "GF_SECURITY_COOKIE_SECURE": "true",
    "GF_LIVE_ALLOWED_ORIGINS": "https://grafana.zup-zup.com,https://jbnu-sugang-helper-grafana.duckdns.org",
}
for key, expected in grafana_domain_settings.items():
    if grafana_environment.get(key) != expected:
        raise SystemExit(f"Grafana domain contract is missing or changed: {key}")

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

alloy = (repo_root / "infra/alloy/config.alloy").read_text(encoding="utf-8")
for required in (
    'discovery.docker "containers"',
    'loki.source.docker "containers"',
    'host             = "http://docker-log-proxy:2375"',
    'refresh_interval = "5s"',
    'target_label  = "job"',
    'source_labels = ["__meta_docker_container_label_com_docker_compose_project"]',
    'regex = "sugang-helper"',
    'action = "keep"',
    'url = "http://loki:3100/loki/api/v1/push"',
    'local.file_match "healthcheck"',
    '__path__ = "/var/lib/sugang-helper-host-jobs/zupzup-https-probe-*.jsonl"',
    'job = "healthcheck"',
    'service = "healthcheck"',
    'loki.source.file "healthcheck"',
    'targets = local.file_match.healthcheck.targets',
    'forward_to = [loki.process.healthcheck.receiver]',
    'loki.process "healthcheck"',
    'format = "RFC3339"',
    'values = ["filename"]',
):
    if required not in alloy:
        raise SystemExit(f"Alloy pipeline is missing: {required}")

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

prometheus = (repo_root / "infra/prometheus/prometheus.yml").read_text(encoding="utf-8")
for required in ("job_name: sugang-helper-app", "app:8081", "/actuator/prometheus"):
    if required not in prometheus:
        raise SystemExit(f"Prometheus config is missing: {required}")

datasources = (repo_root / "infra/grafana/provisioning/datasources/datasource.yml").read_text(encoding="utf-8")
for required in ("http://prometheus:9090", "http://loki:3100"):
    if required not in datasources:
        raise SystemExit(f"Grafana datasource is missing: {required}")

prometheus_mounts = {str(item.get("target")): item for item in services["prometheus"].get("volumes", [])}
if prometheus_mounts.get("/etc/prometheus/rules", {}).get("read_only") is not True:
    raise SystemExit("Prometheus rules must be mounted read-only")
grafana_mounts = {str(item.get("target")): item for item in services["grafana"].get("volumes", [])}
if grafana_mounts.get("/etc/grafana/provisioning/datasources", {}).get("read_only") is not True:
    raise SystemExit("Grafana datasources must be mounted read-only")
if grafana_mounts.get("/var/lib/grafana", {}).get("source") != "grafana_data":
    raise SystemExit("Grafana must retain persistent UI data")
if {"/etc/grafana/provisioning/dashboards", "/var/lib/grafana/dashboards"} & grafana_mounts.keys():
    raise SystemExit("Grafana dashboards are managed through the UI, not file provisioning")
if "GF_DASHBOARDS_DEFAULT_HOME_DASHBOARD_PATH" in grafana_environment:
    raise SystemExit("Imported dashboards must use database preferences rather than a home JSON file")

firstline = re.search(r'firstline\s*=\s*("(?:\\.|[^"\\])*")', alloy)
if not firstline:
    raise SystemExit("App logs must retain JSON and legacy multiline boundaries")
pattern = json.loads(firstline.group(1))
for line in ('{"level":"INFO","message":"one event"}', "2026-11-06 12:00:00 INFO legacy"):
    if not re.match(pattern, line):
        raise SystemExit("App multiline must recognize both JSON and legacy log starts")
if re.match(pattern, "\tat app.Main.run(Main.java:1)"):
    raise SystemExit("Legacy stack frames must remain attached to their log event")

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
  "${prometheus_image}" check config /etc/prometheus/prometheus.yml

docker run --rm \
  --entrypoint /bin/promtool \
  -v "${repo_root}/infra/prometheus:/etc/prometheus:ro" \
  --workdir /etc/prometheus \
  "${prometheus_image}" test rules tests/alerts.test.yml

docker run --rm \
  --entrypoint /bin/promtool \
  -v "${repo_root}/infra/prometheus:/etc/prometheus:ro" \
  --workdir /etc/prometheus \
  "${prometheus_image}" test rules tests/host-alerts.test.yml

echo "observability config validation passed"
