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
from urllib.error import HTTPError, URLError

SPEC = importlib.util.spec_from_file_location("alert_delivery", Path(__file__).with_name("test-alert-receiver.py"))
DELIVERY = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(DELIVERY)
TEST_ID = "fixture-20261108"
PRIVATE_VALUE = "private-response-never-log"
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

    def test_post_is_json_and_uses_no_proxy_or_redirects(self):
        response = MagicMock()
        response.status = 200
        response.__enter__.return_value = response
        opener = MagicMock()
        opener.open.return_value = response
        payload = DELIVERY.build_alert(TEST_ID, "firing", NOW)
        with patch.object(DELIVERY, "build_opener", return_value=opener) as build:
            status = DELIVERY.send_alert("http://127.0.0.1:9093", payload)
        self.assertEqual(status, 200)
        self.assertEqual(build.call_args.args[0].proxies, {})
        self.assertIsInstance(build.call_args.args[1], DELIVERY.NoRedirect)
        request = opener.open.call_args.args[0]
        self.assertEqual(request.full_url, "http://127.0.0.1:9093/api/v2/alerts")
        self.assertEqual(request.method, "POST")
        self.assertEqual(json.loads(request.data), [payload])
        self.assertEqual(opener.open.call_args.kwargs["timeout"], 10)
        response.read.assert_not_called()

    def test_redirect_is_rejected_without_following_it(self):
        self.assertIsNone(DELIVERY.NoRedirect().redirect_request(None, None, 302, "", {}, "https://example.test"))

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
        errors = (URLError(PRIVATE_VALUE), TimeoutError(PRIVATE_VALUE), OSError(PRIVATE_VALUE),
                  HTTPError("http://127.0.0.1:9093", 500, PRIVATE_VALUE, {}, None))
        for error in errors:
            with self.subTest(error=type(error).__name__), patch.object(DELIVERY, "send_alert", side_effect=error) as send:
                code, event = self.invoke("--send", "--confirm-send")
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
