
ALTER TABLE monitoring_checks
    ADD COLUMN next_run_at TIMESTAMPTZ
        NOT NULL DEFAULT CURRENT_TIMESTAMP,

    ADD COLUMN lease_token UUID,

    ADD COLUMN lease_until TIMESTAMPTZ,

    ADD COLUMN consecutive_failures INTEGER
        NOT NULL DEFAULT 0,

    ADD CONSTRAINT chk_consecutive_failures
        CHECK (consecutive_failures >= 0),

    ADD CONSTRAINT chk_monitoring_lease
        CHECK (
            (lease_token IS NULL AND lease_until IS NULL)
            OR
            (lease_token IS NOT NULL AND lease_until IS NOT NULL)
        );

CREATE INDEX idx_monitoring_checks_next_run
    ON monitoring_checks (next_run_at, id)
    WHERE enabled = TRUE;
