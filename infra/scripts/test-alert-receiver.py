#!/usr/bin/env python3
"""Preview or explicitly submit synthetic alerts to an approved local Alertmanager."""
import argparse
from datetime import datetime, timedelta, timezone
import json
import re
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener


class SafeParser(argparse.ArgumentParser):
    def error(self, message):
        self.exit(2, "알림 점검 인자가 올바르지 않습니다. --help를 확인하세요.\n")


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def test_identifier(value):
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_-]{0,63}", value):
        raise ValueError("invalid test identifier")
    return value


def validate_receiver(value):
    match = re.fullmatch(r"http://127\.0\.0\.1:([0-9]{1,5})", value)
    if not match or not 1 <= int(match.group(1)) <= 65535:
        raise ValueError("loopback receiver required")
    return value


def start_timestamp(value):
    if not re.fullmatch(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?Z", value):
        raise ValueError("UTC timestamp required")
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def parser():
    result = SafeParser(description="합성 TEST/RESOLVED 알림. 기본값은 전송하지 않는 미리보기입니다.")
    result.add_argument("--test-id", required=True, type=test_identifier)
    result.add_argument("--starts-at", type=start_timestamp, help="해제 시 최초 전송의 startsAt UTC 시각")
    result.add_argument("--phase", choices=("firing", "resolved"), default="firing")
    result.add_argument("--receiver", type=validate_receiver, default="http://127.0.0.1:9093")
    result.add_argument("--send", action="store_true", help="실제 Alertmanager API에 1회 제출")
    result.add_argument("--confirm-send", action="store_true", help="승인된 수신처의 외부 알림 발생을 확인")
    return result


def utc_timestamp(value):
    return value.isoformat().replace("+00:00", "Z")


def build_alert(test_id, phase, now, starts_at=None):
    test_identifier(test_id)
    end = now + timedelta(minutes=10)
    summary = "TEST: 합성 알림 수신 경로 점검"
    if phase == "resolved":
        end = now
        summary = "RESOLVED: 합성 알림 수신 경로 점검 종료"
    return {
        "labels": {"alertname": "AlertDeliverySmokeTest", "severity": "warning", "environment": "TEST",
                   "service": "sugang-helper", "test_id": test_id},
        "annotations": {"summary": summary,
                        "observed_value": "합성 경보 (실제 측정값 없음)",
                        "threshold": "수신 검증용 합성 조건 (운영 임계값 아님)",
                        "description": "운영 장애와 무관한 승인된 합성 경보입니다.",
                        "first_action": "Slack 점검 ID와 실제 수신 여부를 확인하세요."},
        "startsAt": utc_timestamp(starts_at or now - timedelta(seconds=1)),
        "endsAt": utc_timestamp(end),
    }


def send_alert(receiver, alert):
    validate_receiver(receiver)
    opener = build_opener(ProxyHandler({}), NoRedirect())
    request = Request(receiver + "/api/v2/alerts", data=json.dumps([alert]).encode("utf-8"),
                      headers={"Content-Type": "application/json"}, method="POST")
    with opener.open(request, timeout=10) as response:
        return response.status


def emit_delivery_result(test_id, phase, status, reason, starts_at=None):
    print(json.dumps({"event": "alert_delivery_test", "schemaVersion": 1,
                      "testId": test_id, "phase": phase, "status": status,
                      "reason": reason, "receiptVerified": False, "startsAt": starts_at}, ensure_ascii=False, sort_keys=True))


def main(argv=None):
    options = parser().parse_args(argv)
    if options.send != options.confirm_send:
        emit_delivery_result(options.test_id, options.phase, "blocked", "send_confirmation_required")
        return 2
    now = datetime.now(timezone.utc)
    if options.phase == "resolved" and options.starts_at is None:
        emit_delivery_result(options.test_id, options.phase, "blocked", "original_start_required")
        return 2
    if options.starts_at is not None and options.starts_at > now:
        emit_delivery_result(options.test_id, options.phase, "blocked", "future_start_invalid")
        return 2
    alert = build_alert(options.test_id, options.phase, now, options.starts_at)
    if not options.send:
        emit_delivery_result(options.test_id, options.phase, "preview", "no_request_sent", alert["startsAt"])
        return 0
    try:
        status = send_alert(options.receiver, alert)
    except (HTTPError, URLError, OSError):
        emit_delivery_result(options.test_id, options.phase, "unconfirmed", "request_not_confirmed")
        return 1
    if status != 200:
        emit_delivery_result(options.test_id, options.phase, "unconfirmed", "unexpected_status")
        return 1
    emit_delivery_result(options.test_id, options.phase, "accepted", "check_receiver_for_receipt", alert["startsAt"])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
