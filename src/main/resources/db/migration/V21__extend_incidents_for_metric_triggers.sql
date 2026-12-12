
ALTER TABLE incidents
    ALTER COLUMN check_id DROP NOT NULL;

ALTER TABLE incidents
    ADD COLUMN trigger_id BIGINT
        REFERENCES metric_triggers(id);

ALTER TABLE incidents
    ADD CONSTRAINT chk_incident_source
    CHECK (
        (
            check_id IS NOT NULL
            AND trigger_id IS NULL
        )
        OR
        (
            check_id IS NULL
            AND trigger_id IS NOT NULL
        )
    );

CREATE INDEX idx_incidents_trigger_id
    ON incidents(trigger_id);

CREATE UNIQUE INDEX idx_incidents_single_open_trigger
    ON incidents(trigger_id)
    WHERE status = 'OPEN';
