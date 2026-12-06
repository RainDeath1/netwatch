
DO $$
DECLARE
    constraint_name text;
BEGIN
    SELECT c.conname
    INTO STRICT constraint_name
    FROM pg_constraint c
    JOIN pg_attribute a
        ON a.attrelid = c.conrelid
    WHERE c.conrelid = 'check_results'::regclass
      AND c.contype = 'c'
      AND a.attname = 'status'
      AND c.conkey = ARRAY[a.attnum];

    EXECUTE format(
        'ALTER TABLE check_results DROP CONSTRAINT %I',
        constraint_name
    );
END $$;

ALTER TABLE check_results
    ADD CONSTRAINT chk_check_results_status
    CHECK (status IN ('UP', 'DOWN', 'UNKNOWN'));
