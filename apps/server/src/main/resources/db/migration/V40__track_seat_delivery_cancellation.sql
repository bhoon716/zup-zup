ALTER TABLE seat_notification_deliveries
    ADD COLUMN attempt_started BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN superseded_attempt_tokens JSON NOT NULL DEFAULT (JSON_ARRAY()),
    ADD COLUMN cancelled_at DATETIME(6) NULL,
    ADD INDEX idx_seat_delivery_user_status (user_id, status),
    ADD INDEX idx_seat_delivery_cancelled_at (cancelled_at);
