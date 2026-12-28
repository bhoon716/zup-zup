#!/usr/bin/env bash
set -euo pipefail

workflow_file="${1:-.github/workflows/cd.yml}"
repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
deploy_script="${repo_root}/infra/scripts/deploy-release.sh"

python3 - "${workflow_file}" "${deploy_script}" <<'PY'
import sys
from pathlib import Path

workflow = Path(sys.argv[1]).read_text(encoding="utf-8")
deploy = Path(sys.argv[2]).read_text(encoding="utf-8")
def require(text, fragment, message):
    if fragment not in text:
        raise SystemExit(message)

for fragment in (
    "push:\n    branches: [main]",
    "group: production",
    "cancel-in-progress: false",
    "timeout-minutes:",
    "packages: write",
    "SSH_HOST_PUBLIC_KEY: ${{ vars.SSH_HOST_PUBLIC_KEY }}",
    "StrictHostKeyChecking=yes",
    "UserKnownHostsFile=",
    "ssh-keygen -l -E sha256",
    "docker login ghcr.io",
    "--password-stdin",
    "docker logout ghcr.io",
):
    require(workflow, fragment, f"CD workflow is missing: {fragment}")

for forbidden in ("ssh-keyscan", "sudo", "GHCR_READ_TOKEN"):
    if forbidden in workflow or forbidden in deploy:
        raise SystemExit(f"CD must not use: {forbidden}")

for forbidden in ("systemctl enable", "systemctl start", "daemon-reload"):
    if forbidden in deploy:
        raise SystemExit(f"deployment must not activate new host jobs: {forbidden}")

print("minimal production CD contract passed")
PY
