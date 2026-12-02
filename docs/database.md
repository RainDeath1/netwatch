
# NetWatch — База данных

## 1. Общая информация

В проекте NetWatch используется реляционная
база данных PostgreSQL 17.

Управление структурой базы данных осуществляется
с помощью Flyway.

Для взаимодействия Java-приложения с базой данных
используются Spring Data JPA, Hibernate и JDBC.

## 2. Конфигурация

| Параметр | Значение |
|---|---|
| СУБД | PostgreSQL 17 |
| База данных | netwatch_db |
| Пользователь | netwatch |
| Контейнер | netwatch-postgres |
| Внешний порт | 5434 |
| Внутренний порт | 5432 |
| Схема | public |
| Миграции | Flyway |

Пароль базы данных хранится в переменных окружения.
Файл .env исключён из системы контроля версий.

## 3. Структура базы данных

База данных содержит 13 прикладных таблиц
и одну служебную таблицу Flyway.

| Таблица | Назначение |
|---|---|
| devices | Объекты мониторинга |
| monitoring_checks | Настройки сетевых проверок |
| check_results | Результаты проверок |
| incidents | Активные и закрытые аварии |
| network_interfaces | Сетевые интерфейсы |
| metrics | Числовые показатели оборудования |
| network_links | Связи между устройствами |
| users | Пользователи системы |
| roles | Роли пользователей |
| user_roles | Связь пользователей и ролей |
| notification_settings | Настройки уведомлений |
| notification_history | История уведомлений |
| audit_logs | Журнал действий пользователей |
| flyway_schema_history | История миграций |

## 4. ER-диаграмма

```mermaid
erDiagram
    devices ||--o{ monitoring_checks : has
    monitoring_checks ||--o{ check_results : produces
    monitoring_checks ||--o{ incidents : triggers
    devices ||--o{ network_interfaces : contains
    devices ||--o{ metrics : produces
    network_interfaces o|--o{ metrics : provides
    devices ||--o{ network_links : source
    devices ||--o{ network_links : target
    network_interfaces o|--o{ network_links : source_interface
    network_interfaces o|--o{ network_links : target_interface
    users ||--o{ user_roles : assigned
    roles ||--o{ user_roles : contains
    users o|--o{ audit_logs : performs
    incidents ||--o{ notification_history : triggers
    notification_settings o|--o{ notification_history : configures
```

## 5. Описание основных таблиц

### 5.1. devices

Хранит информацию об оборудовании.

Основные поля:

- id — первичный ключ.
- name — название устройства.
- host — IP-адрес или DNS-имя.
- device_type — тип оборудования.
- description — описание.
- location — расположение.
- enabled — состояние мониторинга.
- created_at — дата создания.
- updated_at — дата изменения.

### 5.2. monitoring_checks

Хранит параметры проверок доступности.

Основные поля:

- id — первичный ключ.
- device_id — идентификатор устройства.
- name — название проверки.
- check_type — ICMP, TCP, HTTP или SNMP.
- port — порт подключения.
- endpoint — дополнительный адрес ресурса.
- interval_seconds — интервал опроса.
- timeout_ms — тайм-аут проверки.
- failure_threshold — порог ошибок.
- enabled — активность проверки.
- status — текущее состояние.
- created_at — дата создания.

Допустимые состояния:

- UNKNOWN.
- UP.
- DOWN.

### 5.3. check_results

Хранит историю выполненных проверок.

Основные поля:

- id.
- check_id.
- status.
- response_time_ms.
- error_message.
- checked_at.

Результаты используются для анализа доступности,
расчёта времени простоя и построения графиков.

### 5.4. incidents

Хранит зарегистрированные аварии.

Основные поля:

- id.
- check_id.
- title.
- description.
- severity.
- status.
- opened_at.
- resolved_at.

Уникальный частичный индекс предотвращает
создание нескольких одновременно открытых
аварий для одной проверки.

### 5.5. network_interfaces

Хранит информацию о сетевых интерфейсах.

Основные поля:

- id.
- device_id.
- interface_index.
- name.
- description.
- mac_address.
- speed_bps.
- admin_status.
- oper_status.
- last_polled_at.
- created_at.

Комбинация device_id и interface_index уникальна.

### 5.6. metrics

Хранит числовые показатели оборудования.

Основные поля:

- id.
- device_id.
- interface_id.
- metric_name.
- metric_value.
- unit.
- collected_at.

Для хранения значений используется NUMERIC(30, 6).

Таблица поддерживает хранение как общих метрик
устройства, так и метрик отдельных интерфейсов.

### 5.7. network_links

Хранит связи между устройствами.

Основные поля:

- id.
- source_device_id.
- target_device_id.
- source_interface_id.
- target_interface_id.
- name.
- link_type.
- created_at.

Связи используются для визуализации топологии.

Принадлежность интерфейсов соответствующим
устройствам должна проверяться приложением.

## 6. Пользователи и безопасность

Для реализации управления доступом используются
таблицы users, roles и user_roles.

Предусмотрены три роли:

- ROLE_ADMIN.
- ROLE_OPERATOR.
- ROLE_VIEWER.

Между пользователями и ролями реализована
связь Many-to-Many.

Пароли пользователей должны храниться
в виде криптографических хешей.

## 7. Уведомления и аудит

Таблица notification_settings содержит настройки
каналов и получателей уведомлений.

Таблица notification_history содержит историю
отправки уведомлений о возникновении и
устранении аварий.

Таблица audit_logs предназначена для регистрации
действий пользователей.

Дополнительная информация об операциях
хранится в формате JSONB.

## 8. Целостность данных

Для обеспечения целостности используются:

- PRIMARY KEY.
- FOREIGN KEY.
- UNIQUE.
- NOT NULL.
- CHECK.
- DEFAULT.

Для связанных данных используются внешние ключи.

Удаление оборудования с существующей историей
ограничивается внешними ключами.

При реализации бизнес-логики необходимо
предусмотреть безопасное отключение устройств
без потери истории мониторинга.

## 9. Индексация

Индексы используются для ускорения:

- Поиска оборудования.
- Получения проверок устройства.
- Получения истории мониторинга.
- Поиска активных аварий.
- Получения метрик за период.
- Получения истории уведомлений.
- Просмотра журнала аудита.

Эффективность индексов будет оцениваться
по мере реализации запросов и тестирования.

## 10. Работа со временем

Для хранения даты и времени используются:

- TIMESTAMPTZ в PostgreSQL.
- Instant в Java.

Такой подход позволяет однозначно определять
время событий независимо от часового пояса.

Отображение времени пользователю выполняется
с учётом настроек интерфейса.

## 11. Миграции Flyway

Файлы миграций располагаются в директории:

src/main/resources/db/migration/

| Версия | Назначение |
|---|---|
| V1 | Создание devices |
| V2 | Создание monitoring_checks |
| V3 | Создание check_results |
| V4 | Создание incidents |
| V5 | Создание network_interfaces |
| V6 | Создание metrics |
| V7 | Создание network_links |
| V8 | Создание users |
| V9 | Создание roles |
| V10 | Создание user_roles |
| V11 | Создание notification_settings |
| V12 | Создание notification_history |
| V13 | Создание audit_logs |

Уже применённые миграции не изменяются.

Для дальнейшего развития структуры базы данных
создаются новые версионированные миграции.

Hibernate работает в режиме ddl-auto: validate.

## 12. Дальнейшее развитие

В процессе разработки предусматривается расширение
структуры базы данных для поддержки:

- Состояния планировщика мониторинга.
- Счётчиков последовательных ошибок.
- Настроек SNMP.
- Хранения состояния между перезапусками.
- Политик хранения истории мониторинга.
- Дополнительных параметров аналитики.

Изменения будут выполняться через Flyway.
