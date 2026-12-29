#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
python3 - "${repo_root}/infra/scripts/deploy-release.sh" <<'PY'
import json
import os
from pathlib import Path
import subprocess
import shutil
import sys
import tempfile

deploy = Path(sys.argv[1])
repo = deploy.parents[2]
workflow = (repo / '.github/workflows/cd.yml').read_text()
package = workflow.split('id: stage\n', 1)[1].split('run: |\n', 1)[1].split('\n      - name:', 1)[0]
app_env = '''GOOGLE_CLIENT_ID=fixture
GOOGLE_CLIENT_SECRET=fixture
GOOGLE_REDIRECT_URI=https://www.zup-zup.com/api/login/oauth2/code/google
DISCORD_CLIENT_ID=fixture
DISCORD_CLIENT_SECRET=fixture
DISCORD_REDIRECT_URI=https://www.zup-zup.com/api/v1/users/discord/callback
'''
source = deploy.read_text()
fixed_root = 'readonly RELEASE_ROOT="/home/ubuntu/jbnu-sugang-helper"'
assert source.count(fixed_root) == 1, "production release root must stay fixed"

docker_stub = '''#!/usr/bin/env python3
import json, os, sys
from pathlib import Path
args = sys.argv[1:]
scenario = os.environ['SCENARIO']
event = 'other'
code, output = 0, ''
if args and args[0] == 'info':
    event = 'docker-info'
elif args[:2] == ['container', 'inspect']:
    event = 'mysql-inspect'
    if '--format' not in args:
        if scenario in ('mysql-fresh', 'mysql-volume-orphan', 'mysql-redefined'): code = 1
    elif 'State.Running' in args[3]:
        output = 'false' if scenario == 'mysql-stopped' else 'true'
    elif 'Mounts' in args[3]:
        output = 'other-volume' if scenario == 'mysql-volume-mismatch' else 'sugang-helper-db-data'
elif args[:2] == ['volume', 'inspect']:
    event = 'mysql-volume'
    if scenario != 'mysql-volume-orphan': code = 1
elif args[:2] == ['image', 'inspect']:
    event = 'mysql-image'
    if scenario == 'mysql-image-pull-fails': code = 1
elif args and args[0] == 'pull':
    event = 'mysql-pull'
    if scenario == 'mysql-image-pull-fails': code = 1
elif args and args[0] == 'ps':
    event = 'mysql-existing'
    if scenario == 'mysql-redefined': output = 'a' * 64
elif args and args[0] == 'exec':
    event = 'mysql-version'
    if scenario == 'mysql-version-invalid': output = 'unknown'
    elif scenario == 'mysql-major-mismatch': output = '8.0.46'
    elif scenario == 'mysql-patch-downgrade': output = '8.4.14'
    elif scenario == 'mysql-patch-upgrade': output = '8.4.12'
    else: output = '8.4.13'
elif args and args[0] == 'run':
    event = 'mysql-target'
    if scenario == 'mysql-target-invalid': output = 'unknown'
    else: output = '/usr/sbin/mysqld  Ver 8.4.13 for Linux'
elif args[:2] == ['network', 'inspect']:
    output = 'sugang-helper-npm'
elif args and args[0] == 'inspect' and '--type' in args:
    event = 'inspect-app'
    if scenario == 'inspect-fails': code = 19
    elif scenario == 'invalid-state': output = 'unknown'
    elif scenario == 'second-running' and args[-1].endswith('2'): output = 'true'
    else: output = 'false'
elif args and args[0] == 'compose':
    root = Path(args[args.index('-f') + 1]).parent
    assert os.environ['APP_BUILD_CONTEXT'] == str(root)
    assert os.environ['APP_ENV_FILE'] == str(root / 'apps/server/.env')
    assert os.environ['APP_PROD_CONFIG_PATH'] == str(root / 'application-prod.yml')
    assert os.environ['IMAGE_TAG'] == '1' * 40
    assert os.environ['APP_IMAGE_NAME'] == 'ghcr.io/fixture/app'
    if 'config' in args and '--format' in args:
        event = 'mysql-config'
        output = json.dumps({'services': {'db': {
            'container_name': 'sugang-helper-mysql', 'image': 'mysql:8.4',
            'volumes': [{'type': 'volume', 'source': 'db_data', 'target': '/var/lib/mysql'}]
        }}, 'volumes': {'db_data': {'name': 'sugang-helper-db-data'}}})
    elif 'stop' in args:
        event = 'stop'
        if scenario == 'stop-fails': code = 73
    elif 'ps' in args:
        event = 'ps-app'
        if scenario != 'no-existing-app':
            output = 'a' * 63 + '1'
            if scenario == 'second-running': output += '\\n' + 'b' * 63 + '2'
    elif 'run' in args and 'migrate' in args:
        event = 'migrate'
        if scenario == 'migration-fails': code = 23
    elif 'up' in args and 'app' in args:
        event = 'app-start'
        if scenario == 'startup-fails': code = 29
with Path(os.environ['COMMAND_TRACE']).open('a') as stream:
    stream.write(json.dumps({'event': event, 'args': args}) + '\\n')
if output: print(output)
raise SystemExit(code)
'''

preflight_errors = {
    'wrong-sha': '허용 경로',
    'wrong-parent': '허용 경로',
    'linked-parent': '허용 경로',
    'missing-sql': '마이그레이션 SQL',
    'missing-rule': 'observability-reliability.yml',
    'missing-resource-rule': 'resource-alerts.yml',
    'invalid-digest': 'FLYWAY_IMAGE',
    'alerting-invalid': 'ALERTING_ENABLED는 true 또는 false여야 합니다.',
    'monitor-installation-fails': '설치된 호스트 검사기와 타이머를',
}
scenarios = {
    **dict.fromkeys(preflight_errors, (False, 0, 0)),
    'monitor-metrics-fails': (False, 0, 0),
    'stop-fails': (False, 0, 0),
    'inspect-fails': (False, 0, 0),
    'invalid-state': (False, 0, 0),
    'second-running': (False, 0, 0),
    'no-existing-app': (True, 1, 1),
    'migration-fails': (False, 1, 0),
    'startup-fails': (False, 1, 1),
    'alerting-enabled': (True, 1, 1),
    'mysql-fresh': (True, 1, 1),
    'mysql-image-pull-fails': (False, 0, 0),
    'mysql-stopped': (False, 0, 0),
    'mysql-volume-orphan': (False, 0, 0),
    'mysql-redefined': (False, 0, 0),
    'mysql-volume-mismatch': (False, 0, 0),
    'mysql-version-invalid': (False, 0, 0),
    'mysql-major-mismatch': (False, 0, 0),
    'mysql-patch-downgrade': (False, 0, 0),
    'mysql-patch-upgrade': (True, 1, 1),
    'mysql-target-invalid': (False, 0, 0),
}

for scenario, (success, migrations, starts) in scenarios.items():
    with tempfile.TemporaryDirectory(prefix='deploy-quiescence-') as tmp:
        root = Path(tmp) / 'release'
        sha = '1' * 40
        parent = root / ('Xstaging' if scenario == 'wrong-parent' else '.staging')
        if scenario == 'linked-parent':
            root.mkdir()
            (root / 'outside').mkdir()
            parent.symlink_to(root / 'outside')
        staging = parent / sha
        staging.parent.mkdir(parents=True, exist_ok=True)
        env = dict(os.environ, RUNNER_TEMP=tmp, GITHUB_OUTPUT=tmp + '/output', IMAGE_TAG=sha, SERVER_DOTENV=app_env)
        subprocess.run(['bash', '-eu', '-c', package], cwd=repo, env=env, check=True)
        staged_path = Path(tmp, 'output').read_text().strip().split('=', 1)[1]
        Path(staged_path).rename(staging)
        assert (staging / 'apps/server/.env').stat().st_mode & 0o777 == 0o600
        if scenario == 'missing-sql':
            sql_dir = staging / 'src/main/resources/db/migration'
            shutil.rmtree(sql_dir)
            sql_dir.mkdir()
        if scenario in ('missing-rule', 'missing-resource-rule'):
            (staging / 'prometheus/rules' / preflight_errors[scenario]).unlink()
        smoke = staging / 'scripts/test-observability-smoke.sh'
        smoke.write_text('#!/bin/sh\nexit 0\n')
        smoke.chmod(0o755)
        validator = staging / 'scripts/validate-alerting-config.sh'
        validator.write_text('#!/bin/sh\nexit 0\n')
        monitor = staging / 'scripts/verify-monitoring-contract.py'
        monitor.write_text(f"import sys\nraise SystemExit(int((sys.argv[1] == 'preflight' and {scenario == 'monitor-installation-fails'}) or (sys.argv[1] == 'metrics' and {scenario == 'monitor-metrics-fails'})))\n")
        digest = 'abc' if scenario == 'invalid-digest' else '0' * 64
        (root / '.env').write_text(f'APP_IMAGE_NAME=ghcr.io/fixture/app\nFLYWAY_IMAGE=fixture@sha256:{digest}\nPROMETHEUS_CONTAINER_NAME=fixture-prometheus\n')
        if scenario.startswith('alerting-'):
            enabled = 'true' if scenario == 'alerting-enabled' else 'invalid'
            with (root / '.env').open('a') as stream:
                stream.write(f'ALERTING_ENABLED={enabled}\n')
        fake_bin = Path(tmp) / 'bin'
        fake_bin.mkdir()
        curl_stub = '#!/bin/sh\nexit 0\n'
        for name, text in [('docker', docker_stub), ('curl', curl_stub)]:
            path = fake_bin / name
            path.write_text(text)
            path.chmod(0o755)
        fixture_script = staging / 'deploy.sh'
        assert fixture_script.read_text() == source
        fixture_script.write_text(source.replace(fixed_root, f'readonly RELEASE_ROOT="{root}"'))
        trace = Path(tmp) / 'commands.jsonl'
        env = dict(os.environ, PATH=str(fake_bin) + os.pathsep + os.environ['PATH'],
                   SCENARIO=scenario, COMMAND_TRACE=str(trace))
        requested_sha = '2' * 40 if scenario == 'wrong-sha' else sha
        result = subprocess.run(['bash', str(fixture_script), requested_sha, str(staging)],
                                env=env, text=True, capture_output=True, timeout=20)
        calls = [json.loads(line) for line in trace.read_text().splitlines()] if trace.exists() else []
        events = [call['event'] for call in calls]
        assert (result.returncode == 0) == success, (scenario, result.stderr)
        assert events.count('migrate') == migrations, (scenario, events)
        assert events.count('app-start') == starts, (scenario, events)
        if migrations and scenario != 'no-existing-app':
            assert events.index('inspect-app') < events.index('migrate'), (scenario, events)
        assert staging.exists() == (scenario in ('wrong-sha', 'wrong-parent', 'linked-parent')), scenario
        if scenario in preflight_errors:
            assert preflight_errors[scenario] in result.stderr, (scenario, result.stderr)
            assert not calls and not (root / 'docker-compose.yml').exists(), scenario
        elif not migrations:
            assert '마이그레이션을 시작하지 않았습니다.' in result.stderr, (scenario, result.stderr)
        if scenario.startswith('mysql-') and not success:
            assert not any('up' in call['args'] for call in calls), (scenario, calls)
            assert 'mysql-version-preflight' in result.stderr, (scenario, result.stderr)
        if migrations and not success:
            assert events[-1] == 'stop' and events.count('stop') == 2, (scenario, events)
        if success:
            assert (root / 'apps/server/.env').stat().st_mode & 0o777 == 0o600
            assert (root / 'scripts/run-host-job.py').stat().st_mode & 0o777 == 0o755
            db_starts = [call['args'] for call in calls if 'up' in call['args'] and 'db' in call['args']]
            assert len(db_starts) == 1 and '--pull' in db_starts[0] and 'never' in db_starts[0], (scenario, db_starts)
        if scenario == 'alerting-enabled':
            compose_calls = [call['args'] for call in calls if call['args'][:1] == ['compose']]
            assert compose_calls and all(any(arg.endswith('/docker-compose.alerting.yml') for arg in args)
                                         for args in compose_calls), compose_calls
            assert any('up' in args and 'alertmanager' in args for args in compose_calls), compose_calls
            assert all('--force-recreate' in args and '--no-deps' in args
                       for args in compose_calls if 'up' in args and 'alertmanager' in args), compose_calls
print(f'deploy quiescence contract passed: {len(scenarios)} isolated scenarios; no Docker/HTTP calls')
PY
