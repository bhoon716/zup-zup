#!/usr/bin/env bash
set -euo pipefail

BASE_SHA="${1:?base tree required}"
TESTED_SHA="${2:?tested tree required}"
changed_paths="$(mktemp)"
trap 'rm -f "$changed_paths"' EXIT
git diff --name-only --no-renames --diff-filter=ACDMT -z "$BASE_SHA" "$TESTED_SHA" > "$changed_paths"
infra=false
web=false
server=false
docker_image=false
restore_contract=false
while IFS= read -r -d '' changed_file; do
  [ -n "${changed_file}" ] || continue
  case "${changed_file}" in
    apps/web/*) web=true ;;
    apps/server/*) server=true ;;
    docs/decisions/*.md|docs/operations/*.md) ;;
    infra/*|docs/operations/*|docs/decisions/*) infra=true ;;
    .github/workflows/ci.yml)
      infra=true
      web=true
      server=true
      docker_image=true
      ;;
    .github/workflows/e2e.yml) web=true ;;
    .github/workflows/*) infra=true ;;
  esac
  case "${changed_file}" in
    apps/server/Dockerfile|apps/server/.dockerignore) docker_image=true ;;
    apps/server/Dockerfile.local|apps/server/.env.example) infra=true ;;
    apps/server/src/main/resources/logback-spring.xml|apps/server/src/main/java/*/logging/*) infra=true ;;
  esac
  case "${changed_file}" in
    apps/server/src/main/resources/db/migration|apps/server/src/main/resources/db/migration/*|.github/workflows/ci.yml|infra/scripts/classify-pr-changes.sh|infra/scripts/restore-schema-contract.py|infra/scripts/verify-mac-restore.sh)
      restore_contract=true
      server=true
      ;;
  esac
done < "$changed_paths"

{
  echo "infra=${infra}"
  echo "web=${web}"
  echo "server=${server}"
  echo "docker_image=${docker_image}"
  echo "restore_contract=${restore_contract}"
} >>"${GITHUB_OUTPUT}"
