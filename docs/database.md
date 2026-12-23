# База данных

[Главная](../README.md) · [Архитектура](architecture.md)

NetWatch использует PostgreSQL 17. В лаборатории база называется `netwatch_db`, пользователь — `netwatch`. Контейнер приложения подключается к `postgres:5432`. Для локального клиента на Windows порт опубликован на `127.0.0.1:5434`.

## Структура

В [миграциях Flyway](../src/main/resources/db/migration) V1–V26 определены 18 прикладных таблиц. Служебная таблица `flyway_schema_history` учитывается отдельно.

| Область | Таблицы | Что хранится |
| --- | --- | --- |
| Опрос | `devices`, `monitoring_checks`, `check_results` | Адреса, параметры проверок и история результатов |
| Аварии | `incidents`, `metric_triggers` | Инциденты и условия срабатывания по метрикам |
| SNMP и метрики | `snmp_profiles`, `network_interfaces`, `metrics` | Версия SNMP, ключ профиля, интерфейсы и измерения |
| Топология | `network_links`, `topology_maps`, `topology_map_nodes`, `topology_map_edges` | Связи оборудования, карты, узлы и рёбра |
| Доступ | `users`, `roles`, `user_roles`, `audit_logs` | Учётные записи, права пользователей и журнал действий |
| Уведомления | `notification_settings`, `notification_history` | Правила, задания на отправку и результат каждой доставки |

## Связи и ограничения

- Устройство может иметь несколько проверок. Запись в `check_results` связана с проверкой через `check_id`. Индекс по проверке и времени ускоряет поиск последних результатов.
- Пара `device_id` и `interface_index` уникальна. Например, интерфейс с индексом 2 может существовать у нескольких устройств.
- В профиле SNMP поле `credential_key` указывает на набор параметров окружения. Для лаборатории используются ключи `CISCO` и `LINUX`.
- V22 добавляет число попыток, время следующей попытки и временную блокировку задания. Уникальный индекс по аварии, правилу и типу события предотвращает повторную постановку одного события для того же действующего правила.
- V23 добавляет функцию `enqueue_incident_notification()`. Она различает открытие аварии и последующее восстановление. V24 вводит версию безопасности пользователя, V25 добавляет таблицы карт.
- V26 создаёт индексы для [порционной очистки истории](deployment.md) по времени и идентификатору.

## Диагностика без изменения данных

Откройте интерактивный клиент из PowerShell или Ubuntu.

~~~bash
docker exec -it netwatch-postgres psql -U netwatch -d netwatch_db
~~~

**Какую миграцию PostgreSQL применил последней?**

~~~sql
SELECT version, description, installed_on, success
FROM flyway_schema_history
ORDER BY installed_rank DESC
LIMIT 5;
~~~

**Какие проверки действительно выполнялись?** Сравните состояние мониторинга и время последнего результата.

~~~sql
SELECT d.name AS device, c.id, c.name, c.enabled, c.status,
       (SELECT max(r.checked_at) FROM check_results r
        WHERE r.check_id = c.id) AS last_check
FROM monitoring_checks c
JOIN devices d ON d.id = c.device_id
ORDER BY c.id;
~~~

**Насколько свежие данные об интерфейсах?** Если время заметно отличается от других строк того же устройства, проверьте, существует ли интерфейс сейчас. Старый статус `UP` не подтверждает его текущую доступность.

~~~sql
SELECT d.name AS device, i.interface_index, i.name,
       i.admin_status, i.oper_status, i.last_polled_at
FROM network_interfaces i
JOIN devices d ON d.id = i.device_id
ORDER BY d.name, i.interface_index;
~~~

**Как прошла доставка?** Сопоставьте номер инцидента, канал и тип события. Запрос не выводит адреса получателей или текст сообщений.

~~~sql
SELECT incident_id, channel, event_type, status,
       attempt_count, created_at, sent_at
FROM notification_history
ORDER BY id DESC
LIMIT 20;
~~~

Для выхода из psql введите `\q`. Перед изменением схемы сохраните резервную копию. Изменения схемы оформляйте новой миграцией, чтобы контрольные суммы уже применённых файлов оставались прежними.
