#!/usr/bin/env python3
import argparse
import filecmp
import json
import math
import subprocess
import time
from pathlib import Path
from urllib.parse import urlencode

TASKS = ("db", "observability", "offhost", "important")
BACKUP_FIELDS = (
    "last_started_timestamp_seconds", "last_completed_timestamp_seconds",
    "last_success_timestamp_seconds", "last_result_success", "running",
    "expected_start_timestamp_seconds", "timeout_seconds",
)
FILES = (
    ("zupzup-host-probe.py", "usr/local/sbin/zupzup-host-probe"),
    ("zupzup-host-probe.service", "etc/systemd/system/zupzup-host-probe.service"),
    ("zupzup-host-probe.timer", "etc/systemd/system/zupzup-host-probe.timer"),
)
BACKUP_FILES = (
    ("zupzup-backup-monitor.py", "usr/local/libexec/zupzup-backup-monitor.py"),
    ("zupzup-backup-monitor.service", "etc/systemd/system/zupzup-backup-monitor.service"),
    ("zupzup-backup-monitor.timer", "etc/systemd/system/zupzup-backup-monitor.timer"),
)


def verify_installation(release, backup, host=Path("/")):
    for source, installed in FILES + (BACKUP_FILES if backup else ()):
        if not filecmp.cmp(release / "systemd" / source, host / installed, shallow=False):
            raise ValueError(f"설치된 모니터링 파일이 릴리스와 다릅니다: {installed}")
    timers = ["zupzup-host-probe.timer"]
    if backup:
        timers.append("zupzup-backup-monitor.timer")
    for timer in timers:
        for command in ("is-active", "is-enabled"):
            if subprocess.run(["systemctl", command, "--quiet", timer], timeout=5).returncode:
                raise ValueError(f"모니터링 타이머 비활성: {timer} ({command})")


def metric_values(samples, name, job, **labels):
    matches = [float(sample["value"][1]) for sample in samples
               if sample["metric"].get("__name__") == name
               and sample["metric"].get("job") == job
               and all(sample["metric"].get(k) == v for k, v in labels.items())]
    if not matches or any(not math.isfinite(value) or value < 0 for value in matches):
        raise ValueError(f"유효 지표 누락 또는 무효: {name} {labels}")
    return matches


def metric(samples, name, job, **labels):
    values = metric_values(samples, name, job, **labels)
    if len(values) != 1:
        raise ValueError(f"단일 지표 중복: {name} {labels}")
    return values[0]


def verify_metrics(samples, backup, now):
    host = "host-jobs"
    for job in (host, "alloy"):
        if metric(samples, "up", job) != 1:
            raise ValueError(f"필수 수집 대상 비정상: {job}")
    if metric(samples, "zupzup_host_storage_probe_success", host) != 1:
        raise ValueError("호스트 저장 공간 검사 실패")
    if not 0 <= now - metric(samples, "zupzup_host_probe_last_run_timestamp_seconds", host) <= 90:
        raise ValueError("호스트 검사 시각 지연")
    for field in ("used_percent", "available_bytes", "inode_used_percent"):
        value = metric(samples, "zupzup_host_filesystem_" + field, host, filesystem="root")
        if field.endswith("percent") and value > 100:
            raise ValueError("호스트 사용률 범위 오류")
    metric_values(samples, "loki_write_entry_propagation_latency_seconds_bucket", "alloy", le="60.0")
    metric_values(samples, "loki_write_entry_propagation_latency_seconds_count", "alloy")
    for name in ("loki_write_sent_entries_total", "loki_write_dropped_entries_total"):
        metric_values(samples, name, "alloy")
    if backup:
        if metric(samples, "zupzup_backup_monitor_success", host) != 1:
            raise ValueError("백업 검사기 실패")
        if not 0 <= now - metric(samples, "zupzup_backup_monitor_last_run_timestamp_seconds", host) <= 300:
            raise ValueError("백업 검사 시각 지연")
        for task in TASKS:
            for field in BACKUP_FIELDS:
                metric(samples, "zupzup_backup_job_" + field, host, task=task)
        metric(samples, "zupzup_backup_bucket_used_bytes", host)
        if metric(samples, "zupzup_backup_bucket_capacity_bytes", host) != 18_000_000_000:
            raise ValueError("백업 저장소 한도 불일치")
        metric(samples, "zupzup_backup_bucket_measured_timestamp_seconds", host)


def query(container):
    expr = '{__name__=~"up|zupzup_host_.*|zupzup_backup_.*|loki_write_.*"}'
    raw = subprocess.check_output(
        ["docker", "exec", container, "wget", "-qO-",
         "http://localhost:9090/api/v1/query?" + urlencode({"query": expr})], timeout=8,
    )
    result = json.loads(raw)
    if result.get("status") != "success":
        raise ValueError("Prometheus 쿼리 실패")
    return result["data"]["result"]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=("preflight", "metrics"))
    parser.add_argument("--release", type=Path)
    parser.add_argument("--container")
    parser.add_argument("--backup", action=argparse.BooleanOptionalAction, default=False)
    args = parser.parse_args()
    try:
        if args.mode == "preflight":
            verify_installation(args.release, args.backup)
        else:
            deadline = time.monotonic() + 90
            while True:
                try:
                    verify_metrics(query(args.container), args.backup, time.time())
                    break
                except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
                    if time.monotonic() >= deadline:
                        raise error
                    time.sleep(5)
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
        parser.exit(1, f"모니터링 계약 검증 실패: {error}\n")
    print(f"모니터링 계약 검증 성공: {args.mode}")


if __name__ == "__main__":
    main()
