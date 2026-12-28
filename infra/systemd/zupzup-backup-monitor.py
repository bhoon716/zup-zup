#!/usr/bin/env python3
import json
import os
import re
import subprocess
import tempfile
from datetime import datetime, timedelta, timezone
from pathlib import Path

KST = timezone(timedelta(hours=9))
UTC = timezone.utc
STATE = Path("/var/lib/sugang-helper-host-jobs")
TASKS = {
    "db": ("jbnu-sugang-helper-db-backup.service", 4, 0, 15 * 60),
    "observability": ("jbnu-sugang-helper-observability-backup.service", 4, 20, 15 * 60),
    "offhost": ("oci-offhost-backup@zupzup.service", 5, 0, 90 * 60),
    "important": ("zup-important-archive.service", 5, 15, 30 * 60),
}
START = "7d4958e842da4a758f6c1cdc7b36dcc5"
FINISH = "39f53479d3a045ac8e11786248231fbf"
FAILED = "be02cf6855d2428ba40df7e9d022f03d"
CAP = 18_000_000_000
STAMP = r"(\d{8}T\d{6}Z)"
DB = re.compile(r"full_backup_" + STAMP + r"_[A-Za-z0-9]{6}")
OBS = re.compile(r"obs_backup_" + STAMP + r"\.tar\.gz")
REMOTE = re.compile(r"VERIFIED (db/|observability/)([A-Za-z0-9_.-]+) bytes=([1-9]\d*)")
EVENT = re.compile(r"VERIFIED important-logs/events/(\d{4}-\d{2}-\d{2})\.jsonl\.gz bytes=([1-9]\d*)")
USAGE = re.compile(r"Bucket usage after upload: (\d+) / (\d+) bytes")
IMPORTANT_USAGE = re.compile(r"IMPORTANT_USAGE (\d+)/(\d+) total=(\d+)/(\d+)")
JOURNAL_LIMIT = 2048


def read_journal():
    cmd = ["journalctl", "--since=-3d", "--no-pager", "-o", "json",
           "--lines", str(JOURNAL_LIMIT),
           "--output-fields=MESSAGE,MESSAGE_ID,UNIT,_SYSTEMD_UNIT,_PID,INVOCATION_ID,_SYSTEMD_INVOCATION_ID,JOB_RESULT,JOB_TYPE,_BOOT_ID"]
    for unit, _, _, _ in TASKS.values():
        cmd += ["-u", unit]
    run = subprocess.run(cmd, text=True, capture_output=True, check=True, timeout=25)
    lines = run.stdout.splitlines()
    if len(lines) >= JOURNAL_LIMIT or len(run.stdout) > 4 * 1024 * 1024:
        raise ValueError("journal evidence exceeds bounded window")
    return [json.loads(line) for line in lines]


def read_active_invocations():
    units = {unit: task for task, (unit, _, _, _) in TASKS.items()}
    cmd = ["systemctl", "show", "--all", "--no-pager",
           "--property=Id,LoadState,ActiveState,SubState,InvocationID", *units]
    run = subprocess.run(cmd, text=True, capture_output=True, check=True, timeout=5)
    if len(run.stdout) > 16 * 1024:
        raise ValueError("systemd state exceeds bounded window")
    active = {}
    for block in run.stdout.strip().split("\n\n"):
        fields = dict(line.split("=", 1) for line in block.splitlines())
        task = units[fields["Id"]]
        state = fields["ActiveState"]
        invocation = fields["InvocationID"]
        if fields["LoadState"] != "loaded" or task in active:
            raise ValueError("invalid systemd unit state")
        if state in {"activating", "deactivating", "reloading", "refreshing"} or (
            state == "active" and fields["SubState"] == "running"
        ):
            if not re.fullmatch(r"[0-9a-f]{32}", invocation) or invocation == "0"*32:
                raise ValueError("missing active invocation ID")
            active[task] = invocation
        elif state in {"inactive", "failed", "active"}:
            active[task] = None
        else:
            raise ValueError("unknown systemd unit state")
    if set(active) != set(TASKS):
        raise ValueError("missing systemd unit state")
    return active


def local_date(epoch):
    return datetime.fromtimestamp(epoch, KST).date()


def scheduled_start(task, now):
    _, hour, minute, _ = TASKS[task]
    today = datetime.fromtimestamp(now, KST).replace(hour=hour, minute=minute, second=0, microsecond=0)
    if now < (today + timedelta(hours=1)).timestamp():
        today -= timedelta(days=1)
    return int(today.timestamp())


def valid_stamp(pattern, name, timestamp, day, task):
    match = pattern.fullmatch(name)
    if not match:
        return False
    try:
        instant = datetime.strptime(match.group(1), "%Y%m%dT%H%M%SZ").replace(tzinfo=UTC)
        _, hour, minute, _ = TASKS[task]
        earliest = datetime(day.year, day.month, day.day, hour, minute, tzinfo=KST)
        return earliest.timestamp() <= instant.timestamp() <= timestamp and instant.astimezone(KST).date() == day
    except ValueError:
        return False


def boot_id():
    value = Path("/proc/sys/kernel/random/boot_id").read_text().strip().replace("-", "")
    if not re.fullmatch(r"[0-9a-f]{32}", value):
        raise ValueError("invalid boot ID")
    return value


def records(entries, now):
    units = {unit: task for task, (unit, _, _, _) in TASKS.items()}
    jobs = {task: {} for task in TASKS}
    for row in entries:
        try:
            ts = int(row["__REALTIME_TIMESTAMP"]) // 1_000_000
        except (KeyError, TypeError, ValueError):
            continue
        if not 0 < ts <= now:
            continue
        manager = row.get("_PID") == "1" and row.get("_SYSTEMD_UNIT") == "init.scope"
        task = units.get(row.get("UNIT") if manager else row.get("_SYSTEMD_UNIT"))
        invocation = row.get("INVOCATION_ID") if manager else row.get("_SYSTEMD_INVOCATION_ID")
        boot = row.get("_BOOT_ID")
        if task is None or not isinstance(invocation, str) or not re.fullmatch(r"[0-9a-f]{32}", invocation):
            continue
        if not isinstance(boot, str) or not re.fullmatch(r"[0-9a-f]{32}", boot):
            continue
        if manager and row.get("JOB_TYPE") != "start":
            continue
        run = jobs[task].setdefault((boot, invocation), {
            "boot": boot, "invocation": invocation, "start": 0, "finish": 0, "ok": False, "messages": [], "observed": 0,
        })
        run["observed"] = max(run["observed"], ts)
        if manager:
            marker = row.get("MESSAGE_ID")
            result = row.get("JOB_RESULT")
            if marker == START:
                run["start"] = ts
            elif (marker == FINISH and result == "done") or marker == FAILED or (
                result in {"failed", "timeout", "dependency", "canceled", "skipped"} and result != "done"
            ):
                if ts >= run["finish"]:
                    run["finish"] = ts
                    run["ok"] = marker == FINISH and result == "done"
        elif isinstance(row.get("MESSAGE"), str):
            run["messages"].append((ts, row["MESSAGE"]))
    return jobs


def evidence(task, run, previous_events):
    completed = run["finish"]
    started = run["start"]
    if not started:
        return False, None
    day = local_date(started)
    verified_run = started <= completed and run["ok"]
    db_ok = obs_ok = False
    event_dates = set()
    usage = None
    for timestamp, message in run["messages"]:
        if timestamp < started or (completed and timestamp > completed):
            continue
        if task == "db" and verified_run:
            try:
                data = json.loads(message)
            except (TypeError, ValueError):
                continue
            if isinstance(data, dict) and (data.get("event"), data.get("status"), data.get("stage")) == (
                "backup_export", "success", "complete"
            ) and isinstance(data.get("bundle"), str):
                db_ok |= valid_stamp(DB, data["bundle"], timestamp, day, "db")
        elif task == "observability" and verified_run:
            prefix = "관측 백업 검증 및 저장 완료: "
            if message.startswith(prefix):
                obs_ok |= valid_stamp(OBS, message[len(prefix):], timestamp, day, "observability")
        elif task == "offhost":
            remote = REMOTE.fullmatch(message)
            if remote and verified_run:
                prefix, name, _ = remote.groups()
                if prefix == "db/" and name.endswith(".tar"):
                    db_ok |= valid_stamp(DB, name[:-4], timestamp, day, "db")
                if prefix == "observability/":
                    obs_ok |= valid_stamp(OBS, name, timestamp, day, "observability")
            match = USAGE.fullmatch(message)
            if match and int(match.group(2)) == CAP and int(match.group(1)) >= 0:
                if usage is None or timestamp >= usage[0]:
                    usage = (timestamp, int(match.group(1)))
        elif task == "important":
            match = EVENT.fullmatch(message)
            if match and verified_run:
                event_dates.add(match.group(1))
            match = IMPORTANT_USAGE.fullmatch(message)
            if match and int(match.group(4)) == CAP and 0 <= int(match.group(1)) <= int(match.group(3)):
                if usage is None or timestamp >= usage[0]:
                    usage = (timestamp, int(match.group(3)))
    if task == "important":
        if verified_run and usage is not None:
            previous_events.update(event_dates)
        expected = (day - timedelta(days=1)).isoformat()
        return verified_run and expected in previous_events and usage is not None, usage
    if task == "offhost":
        return verified_run and db_ok and obs_ok and usage is not None, usage
    return verified_run and (db_ok if task == "db" else obs_ok), None


def outcome_time(run, current_boot, active_invocation, checked_at):
    if run["finish"]:
        return run["finish"]
    if run["start"] and (run["boot"] != current_boot or (
        run["start"] < checked_at and run["invocation"] != active_invocation
    )):
        return run["observed"]
    return 0


def metrics(entries, now, current_boot, active, checked_at):
    jobs = records(entries, now)
    result = [
        f"zupzup_backup_monitor_last_run_timestamp_seconds {now}",
        "zupzup_backup_monitor_success 1",
    ]
    latest_usage = None
    for task, runs in jobs.items():
        last_success = last_completed = last_started = success = 0
        previous_events = set()
        def ended_at(run):
            return outcome_time(run, current_boot, active[task], checked_at)
        for run in sorted(runs.values(), key=lambda r: (ended_at(r), r["start"])):
            last_started = max(last_started, run["start"])
            ok, usage = evidence(task, run, previous_events)
            if usage is not None and (latest_usage is None or usage[0] > latest_usage[0]):
                latest_usage = usage
            ended = ended_at(run)
            if ok:
                last_success = max(last_success, run["finish"])
            if ended and ended >= last_completed:
                last_completed = ended
                success = int(ok)
        running = any(run["start"] > last_completed and not ended_at(run)
                      for run in runs.values())
        labels = f'{{task="{task}"}}'
        values = {
            "last_started_timestamp_seconds": last_started,
            "last_completed_timestamp_seconds": last_completed,
            "last_success_timestamp_seconds": last_success,
            "last_result_success": success,
            "running": int(running),
            "expected_start_timestamp_seconds": scheduled_start(task, now),
            "timeout_seconds": TASKS[task][3],
        }
        result.extend(f"zupzup_backup_job_{name}{labels} {value}" for name, value in values.items())
    if latest_usage is not None:
        result += [f"zupzup_backup_bucket_used_bytes {latest_usage[1]}",
                   f"zupzup_backup_bucket_capacity_bytes {CAP}",
                   f"zupzup_backup_bucket_measured_timestamp_seconds {latest_usage[0]}"]
    return result


def publish(directory, lines):
    descriptor, temporary = tempfile.mkstemp(prefix=".zupzup-backup-monitor.", dir=directory)
    try:
        with os.fdopen(descriptor, "w", encoding="utf-8") as file:
            file.write("\n".join(lines) + "\n")
            file.flush()
            os.fsync(file.fileno())
            os.fchmod(file.fileno(), 0o644)
        os.replace(temporary, directory / "zupzup-backup-monitor.prom")
    finally:
        Path(temporary).unlink(missing_ok=True)


def main():
    try:
        checked_at = int(datetime.now(UTC).timestamp())
        active = read_active_invocations()
        entries = read_journal()
        now = int(datetime.now(UTC).timestamp())
        lines = metrics(entries, now, boot_id(), active, checked_at)
    except (OSError, subprocess.SubprocessError, ValueError, TypeError, KeyError):
        now = int(datetime.now(UTC).timestamp())
        publish(STATE, [f"zupzup_backup_monitor_last_run_timestamp_seconds {now}",
                        "zupzup_backup_monitor_success 0"])
        return 1
    publish(STATE, lines)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
