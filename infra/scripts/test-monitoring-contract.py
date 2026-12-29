#!/usr/bin/env python3
import importlib.util
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("contract", Path(__file__).with_name("verify-monitoring-contract.py"))
contract = importlib.util.module_from_spec(spec)
spec.loader.exec_module(contract)


def sample(name, job, value, **labels):
    return {"metric": {"__name__": name, "job": job, **labels}, "value": [1000, str(value)]}


def samples():
    h = "host-jobs"
    result = [
        sample("up", h, 1), sample("up", "alloy", 1),
        sample("zupzup_host_storage_probe_success", h, 1),
        sample("zupzup_host_probe_last_run_timestamp_seconds", h, 980),
        sample("zupzup_host_filesystem_used_percent", h, 70, filesystem="root"),
        sample("zupzup_host_filesystem_available_bytes", h, 1000, filesystem="root"),
        sample("zupzup_host_filesystem_inode_used_percent", h, 4, filesystem="root"),
        sample("loki_write_entry_propagation_latency_seconds_bucket", "alloy", 20, le="60.0"),
        sample("loki_write_entry_propagation_latency_seconds_count", "alloy", 20),
        sample("loki_write_sent_entries_total", "alloy", 20),
        sample("loki_write_dropped_entries_total", "alloy", 0),
    ]
    return result


class ContractTest(unittest.TestCase):
    def test_healthy_metrics(self):
        data = samples()
        data.append(sample("loki_write_dropped_entries_total", "alloy", 0, reason="outside_loki_retention"))
        contract.verify_metrics(data, False, 1000)

    def test_missing_storage_and_noncanonical_bucket_rejected(self):
        for omitted in ("zupzup_host_storage_probe_success", "loki_write_entry_propagation_latency_seconds_bucket"):
            with self.subTest(omitted=omitted), self.assertRaises(ValueError):
                data = [s for s in samples() if s["metric"]["__name__"] != omitted]
                data.append(sample("loki_write_entry_propagation_latency_seconds_bucket", "alloy", 20, le="60"))
                contract.verify_metrics(data, False, 1000)

    def test_stale_probe_and_invalid_value_rejected(self):
        for name, value in (("zupzup_host_probe_last_run_timestamp_seconds", 800),
                            ("zupzup_host_filesystem_used_percent", 101)):
            with self.subTest(name=name), self.assertRaises(ValueError):
                data = samples()
                next(s for s in data if s["metric"]["__name__"] == name)["value"][1] = str(value)
                contract.verify_metrics(data, False, 1000)

    def test_backup_optional_and_activated_contract(self):
        data = samples()
        with self.assertRaises(ValueError):
            contract.verify_metrics(data, True, 1000)
        h = "host-jobs"
        data += [sample("zupzup_backup_monitor_success", h, 1),
                 sample("zupzup_backup_monitor_last_run_timestamp_seconds", h, 980),
                 sample("zupzup_backup_bucket_capacity_bytes", h, 18000000000),
                 sample("zupzup_backup_bucket_used_bytes", h, 100),
                 sample("zupzup_backup_bucket_measured_timestamp_seconds", h, 900)]
        data += [sample("zupzup_backup_job_" + field, h, 0, task=task)
                 for task in contract.TASKS for field in contract.BACKUP_FIELDS]
        contract.verify_metrics(data, True, 1000)
        data.pop()
        with self.assertRaises(ValueError):
            contract.verify_metrics(data, True, 1000)

    def test_installed_version_and_timer(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            release = root / "release"
            (release / "systemd").mkdir(parents=True)
            for source, installed in contract.FILES + contract.BACKUP_FILES:
                (release / "systemd" / source).write_text("current")
                target = root / installed
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text("current")
            with patch.object(contract.subprocess, "run") as run:
                run.return_value.returncode = 0
                contract.verify_installation(release, True, root)
                run.return_value.returncode = 1
                with self.assertRaises(ValueError):
                    contract.verify_installation(release, False, root)
                (root / contract.FILES[0][1]).write_text("old")
                run.return_value.returncode = 0
                with self.assertRaises(ValueError):
                    contract.verify_installation(release, False, root)


if __name__ == "__main__":
    unittest.main()
