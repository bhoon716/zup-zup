#!/usr/bin/env python3
import importlib.util
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import subprocess
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location(
    "host_probe", Path(__file__).resolve().parents[1] / "systemd" / "zupzup-host-probe.py")
probe = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(probe)


def statvfs():
    return SimpleNamespace(f_frsize=4096, f_blocks=100, f_bfree=20,
                           f_bavail=15, f_files=100, f_ffree=10)


class HostProbeTest(unittest.TestCase):
    def test_metric_and_log_contract(self):
        now = lambda: datetime(2026, 12, 29, 1, 2, 3, tzinfo=timezone.utc)
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary)
            results = iter([(200, .1, 0), (502, .2, 0)])
            metrics = probe.https_metrics(path, lambda _: next(results), now)
            self.assertIn('zupzup_https_probe_success{endpoint="web"} 1', metrics)
            self.assertIn('zupzup_https_probe_success{endpoint="api"} 0', metrics)
            self.assertIn('zupzup_https_probe_status_code{endpoint="api"} 502', metrics)
            self.assertIn('zupzup_https_probe_duration_seconds{endpoint="web"} 0.1', metrics)
            self.assertFalse(any('duration_seconds{endpoint="api"}' in line for line in metrics))
            events = [json.loads(line) for line in (path / "zupzup-https-probe-2026-12-29.jsonl").read_text().splitlines()]
            self.assertEqual(set(events[0]), {"timestamp", "level", "event", "endpoint", "url",
                                              "status_code", "duration_seconds", "curl_exit", "success"})
            self.assertEqual([event["level"] for event in events], ["INFO", "WARN"])
            self.assertEqual([event["success"] for event in events], [1, 0])
            self.assertEqual(events[1]["url"], "https://www.zup-zup.com/api/v1/announcements")

    def test_failed_curl_cannot_be_successful_even_with_2xx(self):
        with tempfile.TemporaryDirectory() as temporary:
            result = probe.https_metrics(Path(temporary), lambda _: (200, .3, 28))
            self.assertEqual(sum('probe_success' in line and line.endswith(' 0') for line in result), 2)
            self.assertFalse(any('duration_seconds' in line for line in result))

    @patch.object(probe.subprocess, "run")
    def test_curl_failure_and_malformed_outputs(self, run):
        for stdout, code, expected in [
            ("200 0.1", 0, (200, .1, 0)),
            ("000 0.07", 6, (0, .07, 6)),
            ("", 28, (0, 0., 28)),
            ("200 nan", 0, (0, 0., 125)),
            ("unexpected", 0, (0, 0., 125)),
        ]:
            run.return_value = SimpleNamespace(stdout=stdout, returncode=code)
            self.assertEqual(probe.request(probe.ENDPOINTS[0][1]), expected)
        for error in (OSError(), subprocess.TimeoutExpired("curl", 8)):
            run.side_effect = error
            self.assertEqual(probe.request(probe.ENDPOINTS[0][1]), (0, 0., 124))
        args, kwargs = run.call_args
        self.assertNotIn("--insecure", args[0])
        self.assertNotIn("--location", args[0])
        self.assertIn("--max-time", args[0])
        self.assertEqual(kwargs["timeout"], 8)

    def test_same_filesystem_only_once_and_distinct_filesystems(self):
        shared = probe.storage_metrics(lambda _: SimpleNamespace(st_dev=123), lambda _: statvfs())
        self.assertEqual(len(shared), 4)
        self.assertTrue(all('docker_data' not in item for item in shared))
        self.assertIn('zupzup_host_storage_probe_success 1', shared)
        separate = probe.storage_metrics(lambda path: SimpleNamespace(st_dev=1 if path == "/" else 2),
                                         lambda _: statvfs())
        self.assertEqual(len(separate), 7)
        self.assertIn('zupzup_host_filesystem_available_bytes{filesystem="root"} 61440', separate)
        self.assertIn('zupzup_host_filesystem_inode_used_percent{filesystem="docker_data"} 90.0', separate)
        self.assertAlmostEqual(float(shared[0].rsplit(" ", 1)[1]), 100 * 80 / 95)

    def test_bad_storage_does_not_publish_false_zero(self):
        def stats(path):
            if path == "/var/lib/docker":
                raise PermissionError()
            return statvfs()
        lines = probe.storage_metrics(lambda path: SimpleNamespace(st_dev=1 if path == "/" else 2), stats)
        self.assertIn('zupzup_host_storage_probe_success 0', lines)
        self.assertTrue(all('docker_data' not in item for item in lines))
        invalid = statvfs()
        invalid.f_files = 0
        self.assertEqual(probe.storage_metrics(lambda _: SimpleNamespace(st_dev=1), lambda _: invalid),
                         ['zupzup_host_storage_probe_success 0'])

    def test_atomic_metrics_and_retention(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            old = directory / "zupzup-host-probe.prom"
            old.write_text("old 1\n")
            with patch.object(probe.os, "replace", side_effect=OSError()):
                with self.assertRaises(OSError):
                    probe.publish(directory, ["new 1"])
            self.assertEqual(old.read_text(), "old 1\n")
            self.assertEqual(list(directory.glob(".zupzup-host-probe.*")), [])
            probe.publish(directory, ["new 1", "more 2"])
            self.assertEqual(old.read_text(), "new 1\nmore 2\n")
            self.assertEqual(old.stat().st_mode & 0o777, 0o644)
            existing = directory / "zupzup-https-probe-2026-12-20.jsonl"
            current = directory / "zupzup-https-probe-2026-12-29.jsonl"
            unrelated = directory / "other.jsonl"
            for path in (existing, current, unrelated):
                path.write_text("log")
            now = 1798495420
            os.utime(existing, (now - 8 * 86400, now - 8 * 86400))
            os.utime(unrelated, (now - 9 * 86400, now - 9 * 86400))
            os.utime(current, (now - 7 * 86400, now - 7 * 86400))
            probe.expire_logs(directory, now)
            self.assertFalse(existing.exists())
            self.assertTrue(current.exists())
            self.assertTrue(unrelated.exists())

    def test_main_writes_complete_snapshot_without_external_requests(self):
        with tempfile.TemporaryDirectory() as temporary:
            directory = Path(temporary)
            root = directory / "root"
            docker_data = directory / "docker"
            root.mkdir()
            docker_data.mkdir()
            completed = [SimpleNamespace(stdout="200 0.01", returncode=0),
                         SimpleNamespace(stdout="000 0.03", returncode=6)]
            with (patch.object(probe, "STATE_DIRECTORY", directory),
                  patch.object(probe, "FILESYSTEMS", (("root", root), ("docker_data", docker_data))),
                  patch.object(probe, "memory_metrics", return_value=["zupzup_host_memory_total_bytes 102400"]),
                  patch.object(probe.subprocess, "run", side_effect=completed) as run):
                probe.main()
            self.assertEqual(run.call_count, 2)
            snapshot = (directory / "zupzup-host-probe.prom").read_text()
            self.assertIn('zupzup_https_probe_success{endpoint="web"} 1', snapshot)
            self.assertIn('zupzup_https_probe_success{endpoint="api"} 0', snapshot)
            self.assertIn('zupzup_host_filesystem_used_percent{filesystem="root"}', snapshot)
            self.assertNotIn('filesystem="docker_data"', snapshot)
            self.assertIn("zupzup_host_storage_probe_success 1", snapshot)
            self.assertIn("zupzup_host_probe_last_run_timestamp_seconds ", snapshot)
            self.assertEqual(len(list(directory.glob("zupzup-https-probe-*.jsonl"))), 1)

    def test_memory_preserves_existing_contract(self):
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "meminfo"
            path.write_text("MemTotal: 100 kB\nMemAvailable: 50 kB\nCached: 10 kB\n")
            self.assertEqual(probe.memory_metrics(path),
                             ["zupzup_host_memory_total_bytes 102400", "zupzup_host_memory_available_bytes 51200"])


if __name__ == "__main__":
    unittest.main()
