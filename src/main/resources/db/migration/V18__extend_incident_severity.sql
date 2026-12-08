
DO $$
DECLARE
    target RECORD;
    constraint_name TEXT;
    constraint_count INTEGER;
BEGIN
    FOR target IN
        SELECT *
        FROM (VALUES
            ('incidents', 'severity'),
            ('monitoring_checks', 'incident_severity'),
            ('notification_settings', 'min_severity')
        ) AS t(table_name, column_name)
    LOOP
        SELECT COUNT(*), MIN(c.conname::text)
        INTO constraint_count, constraint_name
        FROM pg_constraint c
        JOIN pg_attribute a
            ON a.attrelid = c.conrelid
        WHERE c.conrelid = to_regclass(target.table_name)
          AND c.contype = 'c'
          AND a.attname = target.column_name
          AND c.conkey = ARRAY[a.attnum];

        IF constraint_count > 1 THEN
            RAISE EXCEPTION
                'Multiple constraints found for %.%',
                target.table_name,
                target.column_name;
        END IF;

        IF constraint_count = 1 THEN
            EXECUTE format(
                'ALTER TABLE %I DROP CONSTRAINT %I',
                target.table_name,
                constraint_name
            );
        END IF;

        EXECUTE format(
            'ALTER TABLE %I ADD CONSTRAINT %I
             CHECK (%I IN (
                ''WARNING'',
                ''MINOR'',
                ''AVERAGE'',
                ''MAJOR'',
                ''CRITICAL''
             ))',
            target.table_name,
            'chk_' || target.table_name || '_severity_v18',
            target.column_name
        );
    END LOOP;
END $$;
