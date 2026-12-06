ALTER TABLE monitoring_checks
    ADD CONSTRAINT uq_monitoring_check_target
    UNIQUE NULLS NOT DISTINCT
    (device_id, check_type, port, endpoint);