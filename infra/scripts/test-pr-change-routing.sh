#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
git init --bare -q

python3 - "${CI_WORKFLOW:-$root/.github/workflows/ci.yml}" <<'PYWORKFLOW'
import itertools, pathlib, re, subprocess, sys, textwrap

def content(path):
    return '\n'.join(line for line in pathlib.Path(path).read_text().splitlines()
                     if not line.lstrip().startswith('#'))

workflow = content(sys.argv[1]).split('\njobs:\n', 1)[1]
jobs = dict(re.findall(r'^  ([\w-]+):\n(.*?)(?=^  [\w-]+:\n|\Z)', workflow, re.M | re.S))

def require(block, *lines):
    entries = {line.strip() for line in block.splitlines()}
    for line in lines:
        if line not in entries:
            raise SystemExit(f'Workflow contract missing: {line}')

def head(job):
    return jobs[job].split('\n    steps:\n', 1)[0]

def steps(job):
    entries = re.split(r'^      - ', jobs[job].split('\n    steps:\n', 1)[1], flags=re.M)[1:]
    return {block.splitlines()[0]: (idx, block) for idx, block in enumerate(entries)}

require(head('changes'), 'restore_contract: ${{ steps.filter.outputs.restore_contract }}')
require(steps('changes')['id: filter'][1],
        'BASE_SHA: ${{ github.event.pull_request.base.sha }}',
        'run: bash infra/scripts/classify-pr-changes.sh "$BASE_SHA" "$(git rev-parse HEAD)"')
require(head('infra'), "if: needs.changes.outputs.infra == 'true'")
require(steps('infra')['name: Infra 계약 검증'][1], 'bash infra/scripts/test-verify-mac-restore.sh')
require(head('server'), "if: needs.changes.outputs.server == 'true'")
require(head('migration'), 'needs: changes', "if: needs.changes.outputs.server == 'true'")
require(jobs['migration'], 'run: ./gradlew migrationTest --no-daemon')
require(head('web'), "if: needs.changes.outputs.web == 'true'", 'uses: ./.github/workflows/e2e.yml')
require(head('result'), 'if: always()', 'needs: [changes, infra, web, server, migration]')
result = steps('result')['name: 필수 검증 결과 확인'][1]
for job in ('changes', 'infra', 'web', 'server', 'migration'):
    require(result, job.upper() + '_RESULT: ${{ needs.' + job + '.result }}')
for area in ('infra', 'web', 'server'):
    require(result, area.upper() + '_REQUIRED: ${{ needs.changes.outputs.' + area + ' }}')
script = textwrap.dedent(result.split('run: |', 1)[1])

def check_gate(env, expected):
    run = subprocess.run(['bash', '-e', '-c', script], env=env, capture_output=True)
    if (run.returncode == 0) != expected:
        raise SystemExit(f'Unexpected CI gate result for {env}: {run.stdout} {run.stderr}')

for flags in itertools.product(('true', 'false'), repeat=3):
    env = {'CHANGES_RESULT': 'success'}
    for area, flag in zip(('INFRA', 'WEB', 'SERVER'), flags):
        env[area + '_REQUIRED'] = flag
        env[area + '_RESULT'] = 'success' if flag == 'true' else 'skipped'
    env['MIGRATION_RESULT'] = env['SERVER_RESULT']
    check_gate(env, True)
    for key, value in env.items():
        if key.endswith('_RESULT') and value == 'success':
            for error in ('skipped', 'failure', 'cancelled'):
                check_gate({**env, key: error}, False)
check_gate({**env, 'SERVER_REQUIRED': ''}, False)

PYWORKFLOW

tree() {
  local entry blob
  git read-tree --empty
  for entry in "$@"; do
    blob="$(printf '%s' "${entry#*=}" | git hash-object -w --stdin)"
    git update-index --add --cacheinfo "100644,$blob,${entry%%=*}"
  done
  git write-tree
}

expect_route() {
  local base="$1" tested="$2" expected_infra="$3" expected_server="$4" expected_restore="$5" expected_web="${6:-false}" expected_image="${7:-false}"
  : > "$tmp/outputs"
  GITHUB_OUTPUT="$tmp/outputs" bash "$root/infra/scripts/classify-pr-changes.sh" "$base" "$tested"
  if ! grep -qx "infra=$expected_infra" "$tmp/outputs" ||
     ! grep -qx "server=$expected_server" "$tmp/outputs" ||
     ! grep -qx "restore_contract=$expected_restore" "$tmp/outputs" ||
     ! grep -qx "web=$expected_web" "$tmp/outputs" ||
     ! grep -qx "docker_image=$expected_image" "$tmp/outputs"; then
    printf 'Unexpected route for %s -> %s\n' "$base" "$tested" >&2
    cat "$tmp/outputs" >&2
    exit 1
  fi
}

migration=apps/server/src/main/resources/db/migration
empty="$(tree)"
base="$(tree "$migration/V1__base.sql=base-only SQL")"
head="$(tree 'README.md=documentation-only')"
tested="$(tree "$migration/V1__base.sql=base-only SQL" 'README.md=documentation-only')"
expect_route "$base" "$head" false true true
expect_route "$base" "$tested" false false false

expect_route "$base" "$empty" false true true
expect_route "$empty" "$(tree "$migration/.nested/V1.sql.conf=metadata")" false true true
infra="$(tree "$migration/V1__base.sql=modified SQL" 'infra/example.conf=infra edit')"
expect_route "$base" "$infra" true true true
server="$(tree "$migration/V1__base.sql=base-only SQL" 'apps/server/example.java=server edit')"
expect_route "$base" "$server" false true false

web="$(tree 'apps/web/한글 경로.js=web')"
expect_route "$empty" "$web" false false false true
expect_route "$web" "$(tree 'README.md=web')" false false false true
infra_only="$(tree 'infra/사용자 설정=infra')"
expect_route "$infra_only" "$empty" true false false
expect_route "$empty" "$(tree 'docs/decisions/INDEX.md=doc' 'docs/operations/run.md=doc')" false false false
expect_route "$empty" "$(tree 'docs/decisions/INDEX.md=doc' 'infra/compose.yml=edit')" true false false
expect_route "$empty" "$(tree 'docs/operations/run.sh=script')" true false false
expect_route "$empty" "$(tree 'apps/server/Dockerfile.local=local')" true true false
expect_route "$empty" "$(tree 'apps/server/.env.example=config')" true true false
image="$(tree 'apps/server/Dockerfile=docker')"
expect_route "$image" "$empty" false true false false true
helper="$(tree 'infra/scripts/restore-schema-contract.py=contract')"
expect_route "$empty" "$helper" true true true
expect_route "$helper" "$empty" true true true
workflow="$(tree '.github/workflows/ci.yml=workflow')"
expect_route "$empty" "$workflow" true true true true true
expect_route "$empty" "$(tree '.github/workflows/e2e.yml=browser')" false false false true
classifier="$(tree 'infra/scripts/classify-pr-changes.sh=workflow logic')"
expect_route "$empty" "$classifier" true true true
: > "$tmp/outputs"
if GITHUB_OUTPUT="$tmp/outputs" bash "$root/infra/scripts/classify-pr-changes.sh" invalid-ref "$empty" 2>/dev/null; then
  echo 'Classifier succeeded on an invalid ref' >&2
  exit 1
fi
test ! -s "$tmp/outputs"

echo 'PR tested-tree change routing passed'
