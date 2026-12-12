
ALTER TABLE notification_history
    DROP CONSTRAINT chk_notification_status;

ALTER TABLE notification_history
    ADD CONSTRAINT chk_notification_status
    CHECK (
        status IN (
            'PENDING',
            'PROCESSING',
            'SENT',
            'FAILED'
        )
    );

ALTER TABLE notification_history

    ADD COLUMN attempt_count INTEGER
        NOT NULL DEFAULT 0,

    ADD COLUMN next_attempt_at TIMESTAMPTZ
        NOT NULL DEFAULT CURRENT_TIMESTAMP,

    ADD COLUMN last_attempt_at TIMESTAMPTZ,

    ADD COLUMN locked_until TIMESTAMPTZ,

    ADD COLUMN claim_token UUID;

ALTER TABLE notification_history

    ADD CONSTRAINT chk_notification_attempts
        CHECK (attempt_count >= 0),

    ADD CONSTRAINT chk_notification_lock
        CHECK (
            (
                status = 'PROCESSING'
                AND locked_until IS NOT NULL
                AND claim_token IS NOT NULL
            )
            OR
            (
                status <> 'PROCESSING'
                AND locked_until IS NULL
                AND claim_token IS NULL
            )
        );

CREATE UNIQUE INDEX uq_notification_event
    ON notification_history (
        incident_id,
        setting_id,
        event_type
    );

CREATE INDEX idx_notification_pending
    ON notification_history (
        next_attempt_at,
        id
    )
    WHERE status = 'PENDING';

CREATE INDEX idx_notification_expired_lock
    ON notification_history (
        locked_until
    )
    WHERE status = 'PROCESSING';
