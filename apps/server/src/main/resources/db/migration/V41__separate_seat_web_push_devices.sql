ALTER TABLE user_devices ADD COLUMN delivery_eligible_from DATETIME(6) NULL;

UPDATE user_devices
SET delivery_eligible_from = COALESCE(updated_at, created_at, CURRENT_TIMESTAMP(6));

ALTER TABLE seat_notification_deliveries
    ADD COLUMN device_id BIGINT NOT NULL DEFAULT 0,
    DROP INDEX uk_seat_notif_delivery_outbox_user_channel,
    ADD UNIQUE KEY uk_seat_delivery_outbox_user_channel_device (outbox_id, user_id, channel, device_id);

INSERT INTO seat_notification_deliveries
    (outbox_id, user_id, channel, device_id, idempotency_key, status, attempts,
     next_attempt_at, last_error, created_at, updated_at)
SELECT d.outbox_id, d.user_id, d.channel, u.id, UUID(), 'PENDING', d.attempts,
       d.next_attempt_at, d.last_error, d.created_at, d.updated_at
FROM seat_notification_deliveries d
JOIN seat_notification_outbox o ON o.id = d.outbox_id
JOIN user_devices u ON u.user_id = d.user_id AND u.delivery_eligible_from <= o.created_at
WHERE d.channel = 'WEB' AND d.device_id = 0 AND d.status IN ('PENDING', 'PROCESSING')
  AND TRIM(u.auth) <> '' AND TRIM(u.p256dh) <> '';

UPDATE seat_notification_outbox o
SET o.status = CASE
        WHEN EXISTS (SELECT 1 FROM seat_notification_deliveries d
                     WHERE d.outbox_id = o.id AND d.status = 'DLQ') THEN 'DLQ'
        ELSE 'COMPLETED'
    END,
    o.version = COALESCE(o.version, 0) + 1,
    o.updated_at = CURRENT_TIMESTAMP(6)
WHERE o.status = 'PROCESSING'
  AND EXISTS (SELECT 1 FROM seat_notification_deliveries d
              WHERE d.outbox_id = o.id AND d.channel = 'WEB' AND d.device_id = 0
                AND d.status IN ('PENDING', 'PROCESSING'))
  AND NOT EXISTS (SELECT 1 FROM seat_notification_deliveries d
                  WHERE d.outbox_id = o.id AND (d.channel <> 'WEB' OR d.device_id > 0)
                    AND d.status IN ('PENDING', 'PROCESSING'));

DELETE FROM seat_notification_deliveries
WHERE channel = 'WEB' AND device_id = 0 AND status IN ('PENDING', 'PROCESSING');
