#!/usr/bin/env python3
import json
import math
import os
from datetime import datetime
from pathlib import Path
import re
import subprocess
import tempfile
import time

STATE_DIRECTORY = Path("/var/lib/sugang-helper-host-jobs")
ENDPOINTS = (
    ("web", "https://www.zup-zup.com/"),
    ("api", "https://www.zup-zup.com/api/v1/announcements"),
)
FILESYSTEMS = (("root", "/"), ("docker_data", "/var/lib/docker"))


def memory_metrics(path=Path("/proc/meminfo")):
    mapping = {"MemTotal": "total", "MemAvailable": "available"}
    lines = []
    for line in path.read_text().splitlines():
        name, _, value = line.partition(":")
        if name in mapping:
            lines.append(f"zupzup_host_memory_{mapping[name]}_bytes {int(value.split()[0]) * 1024}")
    return lines


def request(url):
    try:
        result = subprocess.run(
            ["curl", "--silent", "--output", "/dev/null",
             "--max-time", "7", "--connect-timeout", "4",
             "--user-agent", "zupzup-host-probe/1.0",
             "--write-out", "%{http_code} %{time_total}", url],
            capture_output=True, text=True, timeout=8, check=False,
        )
    except (OSError, subprocess.TimeoutExpired):
        return 0, 0.0, 124
    fields = result.stdout.split()
    if len(fields) != 2 or not re.fullmatch(r"[0-9]{3}", fields[0]):
        return 0, 0.0, result.returncode or 125
    try:
        duration = float(fields[1])
    except ValueError:
        return 0, 0.0, result.returncode or 125
    if not math.isfinite(duration) or duration < 0:
        return 0, 0.0, result.returncode or 125
    return int(fields[0]), duration, result.returncode


def https_metrics(log_directory, request_fn=request, now=None):
    now = now or (lambda: datetime.now().astimezone())
    lines = []
    for endpoint, url in ENDPOINTS:
        status, duration, curl_exit = request_fn(url)
        success = int(curl_exit == 0 and 200 <= status < 300)
        timestamp = now()
        log = log_directory / f"zupzup-https-probe-{timestamp:%Y-%m-%d}.jsonl"
        event = {
            "timestamp": timestamp.isoformat(timespec="seconds"),
            "level": "INFO" if success else "WARN",
            "event": "https_probe",
            "endpoint": endpoint,
            "url": url,
            "status_code": status,
            "duration_seconds": duration,
            "curl_exit": curl_exit,
            "success": success,
        }
        with log.open("a", encoding="utf-8") as file:
            file.write(json.dumps(event, separators=(",", ":"), allow_nan=False) + "\n")
        log.chmod(0o644)
        labels = f'{{endpoint="{endpoint}"}}'
        lines.extend((
            f"zupzup_https_probe_success{labels} {success}",
            f"zupzup_https_probe_status_code{labels} {status}",
        ))
        if success:
            lines.append(f"zupzup_https_probe_duration_seconds{labels} {duration}")
    return lines


def storage_metrics(stat=os.stat, statvfs=os.statvfs):
    lines = []
    devices = set()
    all_success = True
    for role, path in FILESYSTEMS:
        labels = f'{{filesystem="{role}"}}'
        try:
            device = stat(path).st_dev
            if device in devices:
                continue
            stats = statvfs(path)
            used = stats.f_blocks - stats.f_bfree
            total_available = used + stats.f_bavail
            if (stats.f_frsize <= 0 or stats.f_blocks <= 0
                    or not 0 <= stats.f_bavail <= stats.f_bfree <= stats.f_blocks
                    or total_available <= 0 or stats.f_files <= 0
                    or not 0 <= stats.f_ffree <= stats.f_files):
                raise ValueError("invalid filesystem counters")
            lines.extend((
                f"zupzup_host_filesystem_used_percent{labels} {100 * used / total_available}",
                f"zupzup_host_filesystem_available_bytes{labels} {stats.f_bavail * stats.f_frsize}",
                f"zupzup_host_filesystem_inode_used_percent{labels} {100 * (stats.f_files - stats.f_ffree) / stats.f_files}",
            ))
            devices.add(device)
        except (OSError, ValueError):
            all_success = False
    lines.append(f"zupzup_host_storage_probe_success {int(all_success)}")
    return lines


def publish(directory, lines):
    descriptor, temporary = tempfile.mkstemp(prefix=".zupzup-host-probe.", dir=directory)
    try:
        with os.fdopen(descriptor, "w", encoding="utf-8") as file:
            file.write("\n".join(lines) + "\n")
            file.flush()
            os.fsync(file.fileno())
            os.fchmod(file.fileno(), 0o644)
        os.replace(temporary, directory / "zupzup-host-probe.prom")
    finally:
        Path(temporary).unlink(missing_ok=True)


def expire_logs(directory, current_time):
    for path in directory.glob("zupzup-https-probe-*.jsonl"):
        if (path.is_file() and not path.is_symlink()
                and re.fullmatch(r"zupzup-https-probe-\d{4}-\d{2}-\d{2}\.jsonl", path.name)
                and current_time - path.stat().st_mtime >= 8 * 86400):
            path.unlink()


def main():
    directory = STATE_DIRECTORY
    lines = memory_metrics()
    lines.extend(https_metrics(directory))
    lines.extend(storage_metrics())
    current_time = time.time()
    lines.append(f"zupzup_host_probe_last_run_timestamp_seconds {int(current_time)}")
    publish(directory, lines)
    expire_logs(directory, current_time)


if __name__ == "__main__":
    main()
