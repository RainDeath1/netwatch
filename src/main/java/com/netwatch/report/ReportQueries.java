package com.netwatch.report;

import java.util.List;

enum ReportQueries {
    SUMMARY("Сводка инфраструктуры",
            "По каждому устройству показаны текущие настройки и события периода. Одновременные аварии учитываются отдельно. На конец периода учтены события непосредственно перед правой границей.",
            "Устройство|Адрес|Проверок сейчас|Включено|Аварий за период|Критических|Новых|Открыты на конец|От триггеров",
            """
            WITH events AS (
                SELECT coalesce(c.device_id,t.device_id) device_id, count(*) total,
                    count(*) FILTER (WHERE i.severity='CRITICAL') critical,
                    count(*) FILTER (WHERE i.opened_at >= :start) started,
                    count(*) FILTER (WHERE i.resolved_at IS NULL OR i.resolved_at >= :end) active,
                    count(i.trigger_id) triggered
                FROM incidents i
                LEFT JOIN monitoring_checks c ON c.id=i.check_id
                LEFT JOIN metric_triggers t ON t.id=i.trigger_id
                WHERE i.opened_at < :end AND (i.resolved_at IS NULL OR i.resolved_at > :start)
                GROUP BY 1
            ), checks AS (
                SELECT device_id,count(*) total,count(*) FILTER(WHERE enabled) enabled
                FROM monitoring_checks GROUP BY device_id
            )
            SELECT d.name,d.host,coalesce(c.total,0),coalesce(c.enabled,0),coalesce(e.total,0),
                coalesce(e.critical,0),coalesce(e.started,0),coalesce(e.active,0),coalesce(e.triggered,0)
            FROM devices d LEFT JOIN events e ON e.device_id=d.id LEFT JOIN checks c ON c.device_id=d.id
            WHERE (:device IS NULL OR d.id=:device) AND d.created_at < :end ORDER BY 5 DESC,d.id
            """),
    DEVICES("Оборудование",
            "Настройки и статус приведены на момент формирования по включённым проверкам. Последний опрос и количество результатов относятся к выбранному периоду.",
            "ID|Устройство|Адрес|Тип|Размещение|Мониторинг|Статус сейчас|Опросов|Последний опрос",
            """
            WITH samples AS (
                SELECT c.device_id, count(*) total, max(r.checked_at) latest
                FROM check_results r JOIN monitoring_checks c ON c.id=r.check_id
                WHERE r.checked_at>=:start AND r.checked_at<:end AND (:device IS NULL OR c.device_id=:device)
                GROUP BY c.device_id
            )
            SELECT d.id,d.name,d.host,d.device_type,d.location,CASE WHEN d.enabled THEN 'Вкл.' ELSE 'Откл.' END,
                CASE WHEN NOT d.enabled THEN 'DISABLED'
                     WHEN bool_or(c.status='DOWN') THEN 'DOWN'
                     WHEN bool_or(c.status='UNKNOWN') THEN 'UNKNOWN'
                     WHEN bool_or(c.status='UP') THEN 'UP' ELSE 'UNKNOWN' END,
                coalesce(s.total,0),s.latest
            FROM devices d LEFT JOIN monitoring_checks c ON c.device_id=d.id AND c.enabled
            LEFT JOIN samples s ON s.device_id=d.id
            WHERE (:device IS NULL OR d.id=:device) AND d.created_at<:end
            GROUP BY d.id,s.total,s.latest ORDER BY d.id
            """),
    INCIDENTS("Аварии",
            "Включены все аварии, активные хотя бы часть периода. Даты открытия и восстановления фактические. Длительность ограничена выбранным периодом.",
            "ID|Устройство|Событие|Источник|Важность|Статус сейчас|Открыта|Восстановлена|В периоде, с",
            """
            SELECT i.id,d.name,i.title,CASE WHEN i.trigger_id IS NULL THEN 'Проверка' ELSE 'Триггер' END,
                i.severity,i.status,i.opened_at,i.resolved_at,
                round(extract(epoch FROM (least(coalesce(i.resolved_at,:end),:end)-greatest(i.opened_at,:start))),3)
            FROM incidents i
            LEFT JOIN monitoring_checks c ON c.id=i.check_id LEFT JOIN metric_triggers t ON t.id=i.trigger_id
            JOIN devices d ON d.id=coalesce(c.device_id,t.device_id)
            WHERE (:device IS NULL OR d.id=:device) AND i.opened_at<:end
                AND (i.resolved_at IS NULL OR i.resolved_at>:start)
            ORDER BY i.opened_at DESC,i.id DESC
            """),
    TRIGGERS("Триггеры",
            "Срабатывания и восстановления посчитаны независимо по журналу аварий. Восстановление может относиться к событию, открытому раньше. Состояние и активность текущие.",
            "Устройство|Триггер|Интерфейс|Метрика|Важность|Включён|Состояние|Срабатываний|Восстановлений|Последнее срабатывание|Последнее восстановление",
            """
            SELECT d.name,t.name,n.name,t.metric_name,t.severity,CASE WHEN t.enabled THEN 'Да' ELSE 'Нет' END,t.state,
                count(i.id) FILTER(WHERE i.opened_at>=:start),
                count(i.id) FILTER(WHERE i.resolved_at<:end),
                max(i.opened_at) FILTER(WHERE i.opened_at>=:start),
                max(i.resolved_at) FILTER(WHERE i.resolved_at<:end)
            FROM metric_triggers t JOIN devices d ON d.id=t.device_id
            LEFT JOIN network_interfaces n ON n.id=t.interface_id
            LEFT JOIN incidents i ON i.trigger_id=t.id AND i.opened_at<:end
                AND (i.resolved_at IS NULL OR i.resolved_at>=:start)
            WHERE (:device IS NULL OR d.id=:device) AND t.created_at<:end
            GROUP BY d.id,t.id,n.id ORDER BY 8 DESC,t.id
            """),
    INTERFACES("Сетевые интерфейсы",
            "Скорость усреднена по выборкам. Загрузка показана по максимуму. Ошибки и отбросы — последние накопительные показания за период, включая возможные события до его начала. RX — приём, TX — передача.",
            "Устройство|Интерфейс|RX, бит/с|TX, бит/с|Пик RX, %|Пик TX, %|Ошибки RX|Ошибки TX|Отбросы RX|Отбросы TX|Последний замер",
            """
            WITH measurements AS (
                SELECT interface_id,metric_name,avg(metric_value) mean,max(metric_value) peak,max(collected_at) latest
                FROM metrics WHERE interface_id IS NOT NULL AND (:device IS NULL OR device_id=:device)
                  AND collected_at>=:start AND collected_at<:end
                  AND metric_name IN ('interface.in.bps','interface.out.bps','interface.in.utilization','interface.out.utilization')
                GROUP BY interface_id,metric_name
            ), counters AS (
                SELECT DISTINCT ON (interface_id,metric_name) interface_id,metric_name,metric_value,collected_at
                FROM metrics WHERE interface_id IS NOT NULL AND (:device IS NULL OR device_id=:device)
                  AND collected_at>=:start AND collected_at<:end
                  AND metric_name IN ('interface.in.errors','interface.out.errors','interface.in.discards','interface.out.discards')
                ORDER BY interface_id,metric_name,collected_at DESC,id DESC
            ), readings AS (
                SELECT interface_id,metric_name,mean,peak,latest FROM measurements
                UNION ALL SELECT interface_id,metric_name,metric_value,NULL,collected_at FROM counters
            )
            SELECT d.name,n.name,
                round(max(mean) FILTER(WHERE metric_name='interface.in.bps'),3),
                round(max(mean) FILTER(WHERE metric_name='interface.out.bps'),3),
                round(max(peak) FILTER(WHERE metric_name='interface.in.utilization'),6),
                round(max(peak) FILTER(WHERE metric_name='interface.out.utilization'),6),
                max(mean) FILTER(WHERE metric_name='interface.in.errors'),
                max(mean) FILTER(WHERE metric_name='interface.out.errors'),
                max(mean) FILTER(WHERE metric_name='interface.in.discards'),
                max(mean) FILTER(WHERE metric_name='interface.out.discards'),max(latest)
            FROM network_interfaces n JOIN devices d ON d.id=n.device_id
            LEFT JOIN readings r ON r.interface_id=n.id
            WHERE (:device IS NULL OR d.id=:device) AND n.created_at<:end
            GROUP BY d.id,n.id ORDER BY d.id,n.interface_index
            """);

    final String title, note, sql;
    final List<String> columns;

    ReportQueries(String title, String note, String columns, String sql) {
        this.title = title;
        this.note = note;
        this.columns = List.of(columns.split("[|]"));
        this.sql = sql;
    }
}
