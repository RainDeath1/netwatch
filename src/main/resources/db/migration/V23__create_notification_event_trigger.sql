
CREATE OR REPLACE FUNCTION enqueue_incident_notification()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE

    notification_event VARCHAR(20);

    notification_message TEXT;

    target_device_name TEXT;

    target_device_host TEXT;

BEGIN

    IF TG_OP = 'INSERT' THEN

        IF NEW.status <> 'OPEN' THEN
            RETURN NEW;
        END IF;

        notification_event := 'PROBLEM';

    ELSIF TG_OP = 'UPDATE' THEN

        IF OLD.status = 'OPEN'
            AND NEW.status = 'RESOLVED' THEN

            notification_event := 'RECOVERY';

        ELSE

            RETURN NEW;

        END IF;

    ELSE

        RETURN NEW;

    END IF;

    SELECT d.name, d.host
    INTO target_device_name, target_device_host
    FROM devices d
    WHERE d.id = COALESCE(

        (
            SELECT mc.device_id
            FROM monitoring_checks mc
            WHERE mc.id = NEW.check_id
        ),

        (
            SELECT mt.device_id
            FROM metric_triggers mt
            WHERE mt.id = NEW.trigger_id
        )
    );

    notification_message := format(
        E'NetWatch | %s\nIncident #%s\nSeverity: %s\nDevice: %s (%s)\nTitle: %s\nOriginal details: %s',

        notification_event,

        NEW.id,

        NEW.severity,

        target_device_name,

        target_device_host,

        NEW.title,

        COALESCE(NEW.description, '-')
    );

    IF notification_event = 'PROBLEM' THEN

        INSERT INTO notification_history (
            incident_id,
            setting_id,
            channel,
            recipient,
            event_type,
            message,
            status
        )

        SELECT
            NEW.id,
            ns.id,
            ns.channel,
            ns.recipient,
            notification_event,
            notification_message,
            'PENDING'

        FROM notification_settings ns

        WHERE ns.enabled = TRUE

          AND array_position(
                ARRAY[
                    'WARNING',
                    'MINOR',
                    'AVERAGE',
                    'MAJOR',
                    'CRITICAL'
                ],
                NEW.severity::text
              )
              >=
              array_position(
                ARRAY[
                    'WARNING',
                    'MINOR',
                    'AVERAGE',
                    'MAJOR',
                    'CRITICAL'
                ],
                ns.min_severity::text
              )

        ON CONFLICT (
            incident_id,
            setting_id,
            event_type
        )
        DO NOTHING;

    ELSIF notification_event = 'RECOVERY' THEN

        INSERT INTO notification_history (
            incident_id,
            setting_id,
            channel,
            recipient,
            event_type,
            message,
            status
        )

        SELECT
            NEW.id,
            ns.id,
            ns.channel,
            ns.recipient,
            notification_event,
            notification_message,
            'PENDING'

        FROM notification_history problem

        JOIN notification_settings ns
            ON ns.id = problem.setting_id

        WHERE problem.incident_id = NEW.id

          AND problem.event_type = 'PROBLEM'

          AND ns.enabled = TRUE

          AND ns.notify_on_recovery = TRUE

          AND ns.channel = problem.channel

          AND ns.recipient = problem.recipient

        ON CONFLICT (
            incident_id,
            setting_id,
            event_type
        )
        DO NOTHING;

    END IF;

    RETURN NEW;

END;
$$;

CREATE TRIGGER trg_incident_notification

AFTER INSERT OR UPDATE OF status
ON incidents

FOR EACH ROW

EXECUTE FUNCTION enqueue_incident_notification();
