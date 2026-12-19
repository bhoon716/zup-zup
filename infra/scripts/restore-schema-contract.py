#!/usr/bin/env python3
import pathlib
import re
import sys

TABLES = """
BATCH_JOB_EXECUTION
BATCH_JOB_EXECUTION_CONTEXT
BATCH_JOB_EXECUTION_PARAMS
BATCH_JOB_EXECUTION_SEQ
BATCH_JOB_INSTANCE
BATCH_JOB_SEQ
BATCH_STEP_EXECUTION
BATCH_STEP_EXECUTION_CONTEXT
BATCH_STEP_EXECUTION_SEQ
admin_action_logs
announcements
course_emoji_reviews
course_review_reactions
course_reviews
course_schedules
course_seat_histories
courses
crawler_run_failures
crawler_settings
crawler_status
crawler_term_successes
custom_schedule_times
custom_schedules
dday_settings
feedback_attachments
feedback_replies
feedbacks
flyway_schema_history
inbox_channel_deliveries
notification_histories
schedules
seat_inbox_items
seat_notification_deliveries
seat_notification_outbox
subscription_ends
subscriptions
timetable_entries
timetables
user_devices
users
wishlists
""".strip()


def latest_version(root):
    if root.is_symlink():
        raise SystemExit(f"Flyway 마이그레이션 디렉터리는 심볼릭 링크일 수 없습니다: {root}")
    versions = []
    for path in sorted(root.rglob("*")):
        relative = path.relative_to(root)
        if not path.name.lower().endswith((".sql", ".sql.conf")) and not (
            path.is_symlink() and path.is_dir()
        ):
            continue
        match = re.fullmatch(r"V(0|[1-9][0-9]*)__.+\.sql", path.name)
        if len(relative.parts) != 1 or not match or path.is_symlink() or not path.is_file():
            raise SystemExit(
                f"지원하지 않는 Flyway 파일: {relative} "
                "(최상위 V<정수>__<설명>.sql 일반 파일만 허용)"
            )
        versions.append(int(match.group(1)))
    if not versions:
        raise SystemExit("Flyway 버전 SQL을 찾지 못했습니다.")
    return max(versions)


if __name__ == "__main__":
    if sys.argv[1:] == ["tables"]:
        print(TABLES)
    elif len(sys.argv) == 3 and sys.argv[1] == "version":
        print(latest_version(pathlib.Path(sys.argv[2])))
    else:
        raise SystemExit("usage: restore-schema-contract.py tables | version MIGRATION_DIR")
