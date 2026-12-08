ALTER TABLE monitoring_checks
    ADD COLUMN incident_severity VARCHAR(20)
        NOT NULL DEFAULT 'MAJOR',

    ADD CONSTRAINT chk_incident_severity
        CHECK (
            incident_severity IN (
                'WARNING',
                'MINOR',
                'MAJOR',
                'CRITICAL'
            )
        );