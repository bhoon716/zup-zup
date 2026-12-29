#!/usr/bin/env python3
"""Offline tests: no Docker, credentials, real receiver or socket access."""
import contextlib
from datetime import datetime, timezone
import importlib.util
import io
import json
from pathlib import Path
import unittest
from unittest.mock import MagicMock, patch
from subprocess import TimeoutExpired, CalledProcessError

SPEC = importlib.util.spec_from_file_location("alert_delivery", Path(__file__).with_name("test-alert-receiver.py"))
DELIVERY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(DELIVERY)
TEST_ID = "fixture-20261108"
PRIVATE_VALUE = "private-response-never-log"
CID = "a"*64
RECEIVER = "http://127.0.0.1:19093"
NOW = datetime(2026, 11, 8, 12, 0, tzinfo=timezone.utc)


class AlertDeliveryTest(unittest.TestCase):
    def invoke(self, *args):
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            code = DELIVERY.main(["--test-id", TEST_ID, *args])
        return code, json.loads(output.getvalue())

    def test_default_is_preview_and_does_not_open_receiver(self):
        with patch.object(DELIVERY, "send_alert") as send:
            code, event = self.invoke()
        send.assert_not_called()
        self.assertEqual(code, 0)
        self.assertEqual(event["status"], "preview")
        self.assertEqual(event["phase"], "firing")
        self.assertFalse(event["receiptVerified"])

    def test_sending_requires_both_explicit_switches(self):
        for arguments in (["--send"], ["--confirm-send"]):
            with self.subTest(arguments=arguments), patch.object(DELIVERY, "send_alert") as send:
                code, event = self.invoke(*arguments)
            self.assertEqual(code, 2)
            self.assertEqual(event["reason"], "send_confirmation_required")
            send.assert_not_called()

    def test_synthetic_alert_is_warning_and_resolution_reuses_start(self):
        first = DELIVERY.build_alert(TEST_ID, "firing", NOW)
        self.assertEqual(first["labels"]["severity"], "warning")
        self.assertEqual(first["labels"]["environment"], "TEST")
        original = DELIVERY.start_timestamp(first["startsAt"])
        resolved = DELIVERY.build_alert(TEST_ID, "resolved", NOW, original)
        self.assertEqual(resolved["startsAt"], first["startsAt"])
        self.assertEqual(resolved["labels"], first["labels"])
        self.assertEqual(resolved["endsAt"], DELIVERY.utc_timestamp(NOW))
        with patch.object(DELIVERY, "send_alert") as send:
            code, event = self.invoke("--phase", "resolved", "--send", "--confirm-send")
            self.assertEqual(code, 2)
            self.assertEqual(event["reason"], "original_start_required")
            send.assert_not_called()

    def test_post_is_json_inside_exact_container_without_redirects(self):
        response = MagicMock(stdout=b"HTTP/1.1 200 OK\r\n")
        payload = DELIVERY.build_alert(TEST_ID, "firing", NOW)
        with patch.object(DELIVERY.subprocess, "run", return_value=response) as run:
            status = DELIVERY.send_alert(CID, payload)
        self.assertEqual(status, 200)
        self.assertEqual(run.call_args.args[0], ["docker", "exec", "-i", CID, "/bin/nc", "-w", "5", "127.0.0.1", "9093"])
        self.assertEqual(json.loads(run.call_args.kwargs["input"].split(b"\r\n\r\n")[1]), [payload])
        with patch.object(DELIVERY.subprocess, "run", return_value=MagicMock(stdout=b"HTTP/1.1 302 Found\r\n")) as run:
            self.assertEqual(DELIVERY.send_alert(CID, payload), 302)
            self.assertEqual(run.call_count, 1)

    def test_send_requires_explicit_isolated_receiver_and_exact_container(self):
        with patch.object(DELIVERY, "send_alert") as send:
            code, event = self.invoke("--send", "--confirm-send")
            self.assertEqual((code, event["reason"]), (2, "isolated_receiver_required"))
            code, event = self.invoke("--send", "--confirm-send", "--receiver", "http://127.0.0.1:9093", "--container-id", CID)
            self.assertEqual((code, event["reason"]), (2, "isolated_receiver_unverified"))
            send.assert_not_called()

    def test_container_identity_binding_and_readiness_fail_closed(self):
        good = [CID, "/zup-ops-smoke-20261229T010203Z", True, DELIVERY.IMAGE,
                {"9093/tcp": [{"HostIp": "127.0.0.1", "HostPort": "19093"}]}, None]
        for index, value in ((0, "b"*64), (1, "/sugang-helper-alertmanager"), (2, False),
                             (3, "different-image"), (4, {"9093/tcp": [{"HostIp": "0.0.0.0", "HostPort": "19093"}]}),
                             (5, "sugang-helper")):
            bad = good.copy()
            bad[index] = value
            inspect = MagicMock(stdout="\n".join(json.dumps(v) for v in bad))
            with patch.object(DELIVERY.subprocess, "run", return_value=inspect), patch.object(DELIVERY, "send_alert") as send:
                code, event = self.invoke("--send", "--confirm-send", "--receiver", RECEIVER, "--container-id", CID)
                self.assertEqual((code, event["reason"]), (2, "isolated_receiver_unverified"))
                send.assert_not_called()
        inspect = MagicMock(stdout="\n".join(json.dumps(v) for v in good))
        with patch.object(DELIVERY.subprocess, "run", return_value=inspect), patch.object(DELIVERY, "request_in_container", return_value=503), patch.object(DELIVERY, "send_alert") as send:
            code, event = self.invoke("--send", "--confirm-send", "--receiver", RECEIVER, "--container-id", CID)
            self.assertEqual((code, event["reason"]), (2, "isolated_receiver_unverified"))
            send.assert_not_called()
        with patch.object(DELIVERY.subprocess, "run", return_value=inspect), patch.object(DELIVERY, "request_in_container", return_value=200), patch.object(DELIVERY, "send_alert", return_value=200) as send:
            code, event = self.invoke("--send", "--confirm-send", "--receiver", RECEIVER, "--container-id", CID)
            self.assertEqual((code, event["status"]), (0, "accepted"))
            self.assertEqual(send.call_args.args[0], CID)

    def test_only_explicit_ipv4_loopback_receiver_is_accepted(self):
        for address in ("https://example.test", "http://localhost:9093", "http://127.0.0.2:9093",
                        "http://user:pass@127.0.0.1:9093", "http://127.0.0.1:9093/path",
                        "http://127.0.0.1:9093?secret=1", "http://127.0.0.1:9093#secret",
                        "http://127.0.0.1:9093/", "http://127.0.0.1:0", "http://127.0.0.1:65536"):
            with self.subTest(address=address):
                with self.assertRaises(ValueError):
                    DELIVERY.validate_receiver(address)
        self.assertEqual(DELIVERY.validate_receiver("http://127.0.0.1:19093"), "http://127.0.0.1:19093")

    def test_errors_are_redacted_uncertain_and_never_retried(self):
        errors = (TimeoutExpired(PRIVATE_VALUE, 10), OSError(PRIVATE_VALUE),
                  CalledProcessError(1, PRIVATE_VALUE), ValueError(PRIVATE_VALUE))
        for error in errors:
            with self.subTest(error=type(error).__name__), patch.object(DELIVERY, "verify_isolated_receiver"), patch.object(DELIVERY, "send_alert", side_effect=error) as send:
                code, event = self.invoke("--send", "--confirm-send", "--receiver", RECEIVER, "--container-id", CID)
            self.assertEqual(code, 1)
            self.assertEqual(event["status"], "unconfirmed")
            self.assertNotIn(PRIVATE_VALUE, json.dumps(event))
            self.assertEqual(send.call_count, 1)

    def test_invalid_input_never_echoes_content_or_opens_receiver(self):
        for arguments in (["--test-id", "<@U123>"], ["--test-id", "x" * 65], ["--test-id", ""],
                          ["--receiver", PRIVATE_VALUE], ["--phase", PRIVATE_VALUE], [PRIVATE_VALUE]):
            error = io.StringIO()
            with self.subTest(arguments=arguments), contextlib.redirect_stderr(error), patch.object(DELIVERY, "send_alert") as send:
                with self.assertRaises(SystemExit) as caught:
                    DELIVERY.main(arguments)
            self.assertEqual(caught.exception.code, 2)
            self.assertNotIn(PRIVATE_VALUE, error.getvalue())
            self.assertNotIn("<@U123>", error.getvalue())
            send.assert_not_called()


if __name__ == "__main__":
    unittest.main()
