#!/usr/bin/env python3
import importlib.util
import json
from pathlib import Path
import re
import subprocess
import tempfile
import time
import unittest
import uuid

CONFIG = Path(__file__).resolve().parents[1] / "alertmanager" / "alertmanager.yml"
IMAGE = "prom/alertmanager@sha256:39d8bb3966c694a124428a3a88fbcffd40bd069129ecd47c059f8a3f17c55f3b"
SPEC = importlib.util.spec_from_file_location("isolated_sender", Path(__file__).with_name("test-alert-receiver.py"))
SENDER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(SENDER)


class AlertMessageTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        config = CONFIG.read_text(encoding="utf-8")
        cls.templates = {}
        for name in ("title", "fallback", "text"):
            cls.templates[name] = re.search(r"^        " + name + r": '(.*)'$", config, re.MULTILINE)[1]
        cls.temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.temp.cleanup)
        cls.directory = Path(cls.temp.name)
        cls.directory.chmod(0o755)
        (cls.directory / "webhook").write_text("https://example.invalid/fixture\n")

    def amtool(self, args):
        return subprocess.check_output([
            "docker", "run", "--rm", "--network", "none", "--read-only",
            "--cap-drop", "ALL", "--entrypoint", "/bin/amtool",
            "-v", f"{self.directory}:/fixtures:ro",
            "-v", f"{CONFIG}:/etc/alertmanager/alertmanager.yml:ro",
            "-v", f"{CONFIG.with_name('operations.tmpl')}:/etc/alertmanager/operations.tmpl:ro",
            "-v", f"{self.directory / 'webhook'}:/run/secrets/alertmanager_slack_webhook:ro",
            IMAGE, *args], text=True)

    def render(self, field, alerts, status="firing", common=None):
        for alert in alerts:
            alert["Labels"].setdefault("environment", "PROD")
            alert["Status"] = alert.get("FixtureStatus", status)
            alert.update(StartsAt="2026-12-28T22:00:00Z",
                         EndsAt="2026-12-28T22:05:00Z")
        data = {
            "Status": status, "GroupLabels": {"alertname": alerts[0]["Labels"]["alertname"]},
            "CommonAnnotations": common or {}, "CommonLabels": {"environment": "PROD", "severity": alerts[0]["Labels"]["severity"]}, "Alerts": alerts,
        }
        (self.directory / "alerts.json").write_text(json.dumps(data), encoding="utf-8")
        return self.amtool(["template", "render",
                            "--template.glob=/etc/alertmanager/operations.tmpl",
                            "--template.data=/fixtures/alerts.json",
                            "--template.text=" + self.templates[field]])

    def test_configuration_and_inhibition_scope(self):
        self.assertIn("SUCCESS", self.amtool(["check-config", "/etc/alertmanager/alertmanager.yml"]))
        config = CONFIG.read_text()
        inhibition = config.split("inhibit_rules:", 1)[1].split("receivers:", 1)[0]
        self.assertIn('alertname="HostStorageCritical"', inhibition)
        self.assertIn('alertname="HostStorageWarning"', inhibition)
        self.assertIn("equal: [job, instance, filesystem]", inhibition)
        self.assertIn('alertname="BackupBucketUsageCritical"', inhibition)
        self.assertIn('alertname="BackupBucketUsageWarning"', inhibition)
        self.assertNotIn('alertname="BackupExecutionFailed"', inhibition)

    def test_severity_routes_keep_receiver_and_different_timings(self):
        config = CONFIG.read_text()
        route = config.split("route:", 1)[1].split("inhibit_rules:", 1)[0]
        self.assertRegex(route, r'(?s)group_wait: 30s.*repeat_interval: 4h.*severity="critical".*group_wait: 10s.*repeat_interval: 1h')
        for severity in ("warning", "critical"):
            self.amtool(["config", "routes", "test", "--config.file=/etc/alertmanager/alertmanager.yml",
                         "--verify.receivers=operations-slack", "alertname=Fixture", f"severity={severity}"])

    def test_simultaneous_alerts_inhibit_only_same_cause(self):
        name = "zup-alert-inhibit-" + uuid.uuid4().hex[:10]
        subprocess.check_call(["docker", "run", "-d", "--rm", "--network", "none", "--name", name,
                               "--read-only", "--tmpfs", "/alertmanager:rw,uid=65534,gid=65534",
                               "-v", f"{CONFIG}:/etc/alertmanager/alertmanager.yml:ro",
                               "-v", f"{CONFIG.with_name('operations.tmpl')}:/etc/alertmanager/operations.tmpl:ro",
                               "-v", f"{self.directory / 'webhook'}:/run/secrets/alertmanager_slack_webhook:ro",
                               IMAGE, "--config.file=/etc/alertmanager/alertmanager.yml",
                               "--storage.path=/alertmanager", "--cluster.listen-address="],
                              stdout=subprocess.DEVNULL)
        try:
            def request(path, *args):
                return subprocess.run(["docker", "exec", name, "wget", "-qO-", "-T", "3", *args,
                                       "http://127.0.0.1:9093" + path],
                                      text=True, capture_output=True, timeout=5)
            deadline = time.monotonic() + 10
            while request("/-/ready").returncode and time.monotonic() < deadline:
                time.sleep(0.2)
            self.assertEqual(request("/-/ready").returncode, 0)
            alerts = [
                ("CpuSaturationCritical", "critical", "app", "one", ""),
                ("CpuSaturationWarning", "warning", "app", "one", ""),
                ("CpuSaturationWarning", "warning", "app", "two", ""),
                ("HeapPressureCritical", "critical", "app", "one", ""),
                ("HeapPressureWarning", "warning", "app", "one", ""),
                ("ApiLatencyCritical", "critical", "app", "one", ""),
                ("ApiLatencyWarning", "warning", "app", "one", ""),
                ("DbConnectionTimeout", "critical", "app", "one", ""),
                ("DbConnectionWaiting", "warning", "app", "one", ""),
                ("DbPoolBusy", "warning", "app", "two", ""),
                ("AlloyMetricsUnavailable", "warning", "alloy", "one", ""),
                ("AlloyLogTelemetryUnavailable", "warning", "alloy", "one", ""),
                ("AlloyLogTelemetryUnavailable", "warning", "alloy", "two", ""),
                ("PublicHttpsUnavailable", "critical", "host-jobs", "one", ""),
                ("NotificationReadyBacklogCritical", "critical", "app", "one", "WEB"),
                ("NotificationReadyBacklogOld", "warning", "app", "one", "WEB"),
                ("NotificationReadyBacklogOld", "warning", "app", "one", "EMAIL"),
            ]
            payload = [{"labels": {"alertname": alert, "severity": severity, "job": job,
                                    "instance": instance, **({"channel": channel} if channel else {})}}
                       for alert, severity, job, instance, channel in alerts]
            container_id = subprocess.check_output(["docker", "inspect", "--format", "{{.Id}}", name], text=True).strip()
            self.assertEqual(SENDER.request_in_container(container_id, "POST", "/api/v2/alerts",
                                                         json.dumps(payload).encode("utf-8")), 200)
            expected = {("CpuSaturationWarning", "one", ""),
                        ("HeapPressureWarning", "one", ""),
                        ("ApiLatencyWarning", "one", ""),
                        ("DbConnectionWaiting", "one", ""),
                        ("AlloyLogTelemetryUnavailable", "one", ""),
                        ("NotificationReadyBacklogOld", "one", "WEB")}
            deadline = time.monotonic() + 10
            inhibited = set()
            while time.monotonic() < deadline:
                result = request("/api/v2/alerts")
                self.assertEqual(result.returncode, 0)
                observed = json.loads(result.stdout)
                inhibited = {(item["labels"]["alertname"], item["labels"]["instance"],
                              item["labels"].get("channel", "")) for item in observed
                             if item["status"]["inhibitedBy"]}
                if len(observed) == len(alerts) and inhibited == expected:
                    break
                time.sleep(0.2)
            self.assertEqual(len(observed), len(alerts))
            self.assertEqual(inhibited, expected)
        finally:
            subprocess.run(["docker", "rm", "-f", name], capture_output=True, timeout=10)

    def test_multi_target_title_and_per_alert_text(self):
        alerts = []
        for target in ("web", "api"):
            alerts.append({
                "Labels": {"alertname": "PublicHttpsUnavailable", "severity": "critical", "endpoint": target},
                "Annotations": {
                    "summary": f"공개 HTTPS {target} 응답이 2분 이상 실패했습니다.",
                    "description": "공개 URL 실패 지속",
                    "first_action": "공개 URL 상태 확인",
                    "threshold": "2분 지속",
                },
            })
        for field in ("title", "fallback"):
            self.assertIn("PublicHttpsUnavailable", self.render(field, alerts))
        message = self.render("text", alerts)
        for target in ("web", "api"):
            self.assertIn(f"대상 경보: 공개 HTTPS {target}", message)
        self.assertEqual(message.count("첫 대응: 공개 URL 상태 확인"), 2)
        self.assertEqual(message.count("기준: 2분 지속"), 2)
        resolved = self.render("text", alerts, "resolved")
        self.assertIn("감지 조건 해제", resolved)
        self.assertIn("대상 경보: 공개 HTTPS web", resolved)
        self.assertNotIn("첫 대응: 공개 URL 상태 확인", resolved)

    def test_backup_alert_clearance_is_not_verified_success(self):
        alerts = [{"Labels": {"alertname": "BackupExecutionFailed", "severity": "warning", "task": "db"},
                   "Annotations": {"summary": "백업 실행 실패", "first_action": "기록 확인"}}]
        resolved = self.render("text", alerts, "resolved")
        self.assertIn("백업 성공 확인은 별도 필요", resolved)
        self.assertIn("기록 만료로 경보가 해제될 수 있습니다", resolved)
        self.assertNotIn("첫 대응: 기록 확인", resolved)

    def test_notification_alerts_identify_each_channel_and_provider(self):
        for label, display, alertname in (
            ("channel", "채널", "NotificationDeadLettered"),
            ("provider", "제공자", "NotificationProviderSustainedFailure"),
        ):
            alerts = [{"Labels": {"alertname": alertname, "severity": "warning", label: target},
                       "Annotations": {"summary": "알림 장애"}} for target in ("EMAIL", "WEB")]
            message = self.render("text", alerts)
            self.assertEqual(message.count(f"{display}: EMAIL"), 1)
            self.assertEqual(message.count(f"{display}: WEB"), 1)
            resolved = self.render("text", alerts, "resolved")
            self.assertIn(f"{display}: EMAIL", resolved)
            self.assertIn(f"{display}: WEB", resolved)

    def test_mixed_status_kst_values_links_and_redaction(self):
        alerts = [
            {"Labels": {"alertname": "NotificationReadyBacklogOld", "severity": "warning", "channel": "WEB",
                        "job": "sugang-helper-app", "instance": "http://private.example/secret", "userId": "123456789"},
             "Annotations": {"summary": "전송 대기 지연", "observed_value": "120.5초", "threshold": ">60초",
                             "description": "token=private-token", "first_action": "대기열 확인"}},
            {"Labels": {"alertname": "NotificationReadyBacklogOld", "severity": "warning", "channel": "EMAIL"},
             "FixtureStatus": "resolved",
             "Annotations": {"summary": "전송 대기 지연", "threshold": ">60초",
                             "first_action": "https://private.example?credential=hidden"}},
        ]
        message = self.render("text", alerts)
        self.assertIn("경보 관측값: 120.5초", message)
        self.assertIn("마지막 경보 관측값: 미확인", message)
        self.assertIn("해제 후 측정값: 미확인", message)
        self.assertIn("2026-12-29 07:00:00 KST", message)
        self.assertIn("2026-12-29 07:05:00 KST", message)
        self.assertIn("https://grafana.zup-zup.com/d/zup-zup-operations", message)
        self.assertIn("2026-12-29-operational-alert-messages.md", message)
        for forbidden in ("private.example", "private-token", "123456789", "credential=hidden"):
            self.assertNotIn(forbidden, message)

    def test_existing_application_alert_preserves_message(self):
        summary = "앱 메트릭 수집이 중단되었습니다."
        alerts = [{"Labels": {"alertname": "ApplicationMetricsUnavailable", "severity": "critical"},
                   "Annotations": {"summary": summary, "description": "앱 상태를 지표로 확인할 수 없습니다.",
                                    "first_action": "앱 상태 확인", "observed_value": "수집 실패 (up=0)",
                                    "threshold": "수집 실패·누락 2분"}}]
        title = self.render("title", alerts, common={"summary": summary})
        self.assertIn(summary, title)
        message = self.render("text", alerts)
        self.assertIn("앱 상태를 지표로 확인할 수 없습니다.", message)
        self.assertIn("경보 관측값: 수집 실패 (up=0)", message)
        self.assertIn("기준: 수집 실패·누락 2분", message)
        self.assertIn("환경: PROD", message)


if __name__ == "__main__":
    unittest.main()
