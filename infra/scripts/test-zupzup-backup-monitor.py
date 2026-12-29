#!/usr/bin/env python3
import importlib.util
import json
import tempfile
import unittest
from datetime import datetime
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch

SPEC = importlib.util.spec_from_file_location(
    "backup_monitor", Path(__file__).resolve().parents[1] / "systemd" / "zupzup-backup-monitor.py")
monitor = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(monitor)


def epoch(day, hour, minute=0):
    return int(datetime(2026, 12, day, hour, minute, tzinfo=monitor.KST).timestamp())


BOOT = "1"*32
PREVIOUS_BOOT = "2"*32


def run(task, start, finish, invocation, messages=(), ok=True, boot=BOOT):
    unit = monitor.TASKS[task][0]
    def manager(timestamp, marker, **fields):
        return dict(_PID="1", _SYSTEMD_UNIT="init.scope", UNIT=unit,
                    INVOCATION_ID=invocation, MESSAGE_ID=marker, JOB_TYPE="start", _BOOT_ID=boot,
                    __REALTIME_TIMESTAMP=str(timestamp * 1_000_000), **fields)
    rows = [manager(start, monitor.START)]
    rows.extend({"_SYSTEMD_UNIT": unit, "_SYSTEMD_INVOCATION_ID": invocation, "_BOOT_ID": boot,
                 "__REALTIME_TIMESTAMP": str((start + 1) * 1_000_000),
                 "MESSAGE": message} for message in messages)
    if finish:
        rows.append(manager(finish, monitor.FINISH if ok else monitor.FAILED,
                            JOB_RESULT="done" if ok else "failed"))
    return rows


def values(rows, now, active=None, checked_at=None):
    states = dict.fromkeys(monitor.TASKS)
    states.update(active or {})
    return dict(line.rsplit(" ", 1) for line in monitor.metrics(rows, now, BOOT, states, checked_at or now))


def job(name, field):
    return f'zupzup_backup_job_{field}{{task="{name}"}}'


class BackupMonitorTest(unittest.TestCase):
    def test_daily_verified_jobs_and_latest_usage(self):
        db = json.dumps({"event": "backup_export", "stage": "complete", "status": "success",
                         "bundle": "full_backup_20261228T190000Z_abc123"})
        rows = run("db", epoch(29,4), epoch(29,4,1), "a"*32, [db])
        rows += run("observability", epoch(29,4,20), epoch(29,4,21), "b"*32,
                    ["관측 백업 검증 및 저장 완료: obs_backup_20261228T192000Z.tar.gz"])
        rows += run("offhost", epoch(29,5), epoch(29,5,1), "c"*32, [
            "VERIFIED db/full_backup_20261228T190000Z_abc123.tar bytes=1",
            "VERIFIED observability/obs_backup_20261228T192000Z.tar.gz bytes=2",
            "Bucket usage after upload: 3 / 18000000000 bytes"])
        rows += run("important", epoch(29,5,15), epoch(29,5,16), "d"*32, [
            "VERIFIED important-logs/events/2026-12-28.jsonl.gz bytes=3",
            "IMPORTANT_USAGE 3/12000000000 total=6/18000000000"])
        result = values(rows, epoch(29,7))
        for task in monitor.TASKS:
            self.assertEqual(result[job(task,"last_result_success")], "1")
            self.assertGreaterEqual(int(result[job(task,"last_success_timestamp_seconds")]),
                                    int(result[job(task,"expected_start_timestamp_seconds")]))
        self.assertEqual(result["zupzup_backup_bucket_used_bytes"], "6")

    def test_offhost_exit_zero_without_fresh_both_archives_is_failure(self):
        for candidate in (
            ["VERIFIED db/full_backup_20261227T190000Z_abc123.tar bytes=1",
             "VERIFIED observability/obs_backup_20261228T192000Z.tar.gz bytes=2"],
            ["VERIFIED db/full_backup_20261228T180000Z_abc123.tar bytes=1",
             "VERIFIED observability/obs_backup_20261228T192000Z.tar.gz bytes=2"],
            ["VERIFIED db/full_backup_20261228T190000Z_abc123.tar bytes=1"],
            [],
        ):
            rows = run("offhost", epoch(29,5), epoch(29,5,1), "c"*32,
                       candidate + ["Bucket usage after upload: 3 / 18000000000 bytes"])
            result = values(rows, epoch(29,7))
            self.assertEqual(result[job("offhost","last_result_success")], "0")
            self.assertEqual(result[job("offhost","last_success_timestamp_seconds")], "0")

    def test_failed_retry_preserves_last_success_and_running_status(self):
        proof = json.dumps({"event": "backup_export", "stage": "complete", "status": "success",
                            "bundle": "full_backup_20261228T190000Z_abc123"})
        rows = run("db", epoch(29,4), epoch(29,4,1), "a"*32, [proof])
        rows += run("db", epoch(29,5), epoch(29,5,1), "b"*32, [proof], ok=False)
        rows += run("db", epoch(29,6), 0, "c"*32)
        result = values(rows, epoch(29,7), {"db": "c"*32})
        self.assertEqual(result[job("db","last_result_success")], "0")
        self.assertEqual(result[job("db","last_success_timestamp_seconds")], str(epoch(29,4,1)))
        self.assertEqual(result[job("db","running")], "1")

    def test_previous_boot_interruption_is_failed_not_running(self):
        proof = json.dumps({"event": "backup_export", "stage": "complete", "status": "success",
                            "bundle": "full_backup_20261228T190000Z_abc123"})
        rows = run("db", epoch(29,4), 0, "a"*32, [proof], boot=PREVIOUS_BOOT)
        result = values(rows, epoch(29,7))
        self.assertEqual(result[job("db","running")], "0")
        self.assertEqual(result[job("db","last_result_success")], "0")
        self.assertGreater(int(result[job("db","last_completed_timestamp_seconds")]), 0)
        self.assertEqual(result[job("db","last_success_timestamp_seconds")], "0")
        rows += run("db", epoch(29,6), epoch(29,6,1), "b"*32, [proof])
        result = values(rows, epoch(29,7))
        self.assertEqual(result[job("db","last_result_success")], "1")
        self.assertEqual(result[job("db","last_success_timestamp_seconds")], str(epoch(29,6,1)))

    def test_same_boot_canceled_invocation_is_failed_not_running(self):
        rows = run("db", epoch(29,4), 0, "a"*32)
        result = values(rows, epoch(29,7))
        self.assertEqual(result[job("db","running")], "0")
        self.assertEqual(result[job("db","last_result_success")], "0")
        self.assertEqual(result[job("db","last_completed_timestamp_seconds")], str(epoch(29,4)))
        self.assertEqual(result[job("db","last_success_timestamp_seconds")], "0")
        result = values(rows, epoch(29,7), {"db": "a"*32})
        self.assertEqual(result[job("db","running")], "1")
        result = values(rows, epoch(29,7), checked_at=epoch(29,4))
        self.assertEqual(result[job("db","running")], "1")

    def test_failed_or_unfinished_upload_retains_verified_usage_not_success(self):
        rows = run("offhost", epoch(29,5), epoch(29,5,1), "c"*32, [
            "VERIFIED db/full_backup_20261228T190000Z_abc123.tar bytes=1",
            "VERIFIED observability/obs_backup_20261228T192000Z.tar.gz bytes=2",
            "Bucket usage after upload: 16000000000 / 18000000000 bytes"], ok=False)
        self.assertEqual(values(rows, epoch(29,7))["zupzup_backup_bucket_used_bytes"], "16000000000")
        rows += run("important", epoch(29,5,15), 0, "d"*32, [
            "VERIFIED important-logs/events/2026-12-28.jsonl.gz bytes=3",
            "IMPORTANT_USAGE 3/12000000000 total=17000000000/18000000000"])
        result = values(rows, epoch(29,7), {"important": "d"*32})
        self.assertEqual(result["zupzup_backup_bucket_used_bytes"], "17000000000")
        self.assertEqual(result[job("offhost","last_success_timestamp_seconds")], "0")
        self.assertEqual(result[job("important","last_success_timestamp_seconds")], "0")
        self.assertEqual(result[job("important","running")], "1")

    def test_important_requires_yesterday_and_prior_verified_receipt(self):
        missing = run("important", epoch(29,5,15), epoch(29,5,16), "d"*32, [
            "VERIFIED important-logs/events/2026-12-26.jsonl.gz bytes=1",
            "IMPORTANT_USAGE 1/12000000000 total=2/18000000000"])
        self.assertEqual(values(missing,epoch(29,7))[job("important","last_result_success")],"0")
        existing = run("important", epoch(29,5), epoch(29,5,1), "a"*32, [
            "VERIFIED important-logs/events/2026-12-28.jsonl.gz bytes=1",
            "IMPORTANT_USAGE 1/12000000000 total=2/18000000000"])
        self.assertEqual(values(existing+missing,epoch(29,7))[job("important","last_result_success")],"1")

    def test_deadline_changes_at_kst_expected_plus_one_hour(self):
        self.assertEqual(monitor.scheduled_start("db", epoch(29,4,59)), epoch(28,4))
        self.assertEqual(monitor.scheduled_start("db", epoch(29,5)), epoch(29,4))
        self.assertEqual(monitor.scheduled_start("important", epoch(29,6,14)), epoch(28,5,15))
        self.assertEqual(monitor.scheduled_start("important", epoch(29,6,15)), epoch(29,5,15))

    def test_untrusted_or_orphaned_proof_cannot_mark_success(self):
        rows = run("offhost", epoch(29,5), epoch(29,5,1), "c"*32, [
            "VERIFIED db/full_backup_20261228T190000Z_abc123.tar bytes=1",
            "VERIFIED observability/obs_backup_20261228T192000Z.tar.gz bytes=2",
            "Bucket usage after upload: 3 / 18000000000 bytes"])
        rows[1]["_BOOT_ID"] = PREVIOUS_BOOT
        self.assertEqual(values(rows,epoch(29,7))[job("offhost","last_result_success")],"0")
        rows[1]["_BOOT_ID"] = BOOT
        rows[1]["_SYSTEMD_INVOCATION_ID"] = "b"*32
        self.assertEqual(values(rows,epoch(29,7))[job("offhost","last_result_success")],"0")
        rows[-1]["_PID"] = "42"
        self.assertEqual(values(rows,epoch(29,7), {"offhost": "c"*32})[job("offhost","last_completed_timestamp_seconds")],"0")

    def test_systemd_state_requires_all_units_and_active_invocation(self):
        blocks = []
        for task, (unit, _, _, _) in monitor.TASKS.items():
            active = task == "db"
            blocks.append("\n".join([
                f"Id={unit}", "LoadState=loaded",
                f"ActiveState={'activating' if active else 'inactive'}",
                f"SubState={'start' if active else 'dead'}",
                f"InvocationID={'a'*32 if active else '0'*32}",
            ]))
        with patch.object(monitor.subprocess, "run", return_value=SimpleNamespace(stdout="\n\n".join(blocks))):
            self.assertEqual(monitor.read_active_invocations(), {
                "db": "a"*32, "observability": None, "offhost": None, "important": None,
            })
        with patch.object(monitor.subprocess, "run", return_value=SimpleNamespace(stdout="\n\n".join(blocks[:-1]))):
            with self.assertRaises(ValueError):
                monitor.read_active_invocations()

    def test_collection_failure_publish_only_unknown_result(self):
        with tempfile.TemporaryDirectory() as directory:
            with patch.object(monitor,"STATE",Path(directory)), patch.object(monitor,"read_active_invocations",side_effect=ValueError()):
                self.assertEqual(monitor.main(),1)
            output=(Path(directory)/"zupzup-backup-monitor.prom").read_text()
            self.assertIn("zupzup_backup_monitor_success 0",output)
            self.assertNotIn("backup_job_last_result_success",output)
            self.assertNotIn("backup_bucket_used_bytes",output)


if __name__ == "__main__":
    unittest.main()
