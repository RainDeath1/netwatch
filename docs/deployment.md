# Развёртывание NetWatch

[Главная](../README.md) · [Первый запуск](#первый-запуск) · [Лаборатория](#лаборатория) · [Ansible](#ansible)

## Первый запуск

Этот сценарий предназначен для новой установки на свободном Docker-хосте. Он поднимает приложение, PostgreSQL и Mailpit. Для уже настроенного стенда перейдите к [Ansible](#ansible) и сохраните существующий `.env`.

Понадобятся Git, Docker с Linux-контейнерами и Compose с поддержкой `--wait`. На Windows запустите Docker Desktop. Освободите порты 8080, 8026 и 5434. Убедитесь, что имя контейнера `netwatch-postgres` и подсеть `172.21.0.0/16` свободны. Вторая копия репозитория на том же Docker-хосте может конфликтовать с существующей лабораторией.

### 1. Получите проект

В PowerShell выполните команды в родительской папке будущего проекта.

~~~powershell
git clone https://github.com/RainDeath1/netwatch.git
Set-Location netwatch
Copy-Item .env.example .env
notepad .env
~~~

### 2. Настройте доступ

Только для пустой базы задайте следующие параметры в `.env`. Замените оба значения в угловых скобках разными уникальными паролями. Для администратора используйте от 12 символов до 72 байт. Оставьте каждую переменную в файле один раз. Для первого запуска не задавайте `COMPOSE_FILE`.

~~~dotenv
DB_PASSWORD=<пароль PostgreSQL>
NW_CREATE_ADMIN=true
NW_ADMIN_PASSWORD=<пароль администратора>
NW_MONITORING=false
NW_SNMP=false
NW_DELIVERY=false
~~~

Храните файл локально. Команда `git check-ignore -v .env` должна показать правило исключения. Не публикуйте полный вывод `docker compose config`, он может содержать секреты.

### 3. Соберите и запустите три сервиса

Выполняйте команды из корня проекта. Если проверка конфигурации завершается с ошибкой, исправьте её до запуска.

~~~powershell
$base = @('-f', 'compose.yaml', '-f', 'compose.override.yaml')
docker compose @base config --quiet
docker compose @base config --services
docker compose @base up -d --build --wait --wait-timeout 180
docker compose @base ps
Invoke-RestMethod http://localhost:8080/actuator/health
~~~

Ожидаются `postgres`, `mailpit`, `app` и статус приложения `UP`. Во время первой сборки Docker скачает базовые образы и зависимости Gradle. Отдельно запускать приложение из IDEA при занятом порте 8080 не нужно.

### 4. Войдите и отключите создание администратора

Откройте [страницу входа](http://localhost:8080/login). Введите `admin` и выбранный пароль. После успешного входа удалите из `.env` строки `NW_CREATE_ADMIN` и `NW_ADMIN_PASSWORD`. Сохраните `DB_PASSWORD`. Для первой проверки установите `NW_MONITORING=true`. В том же окне PowerShell пересоздайте только приложение.

~~~powershell
docker compose @base up -d --no-deps --force-recreate --wait app
~~~

После повторного входа добавьте в разделе «Оборудование» сервер с адресом `127.0.0.1`. В разделе «Проверки» создайте для него HTTP-проверку с адресом `http://127.0.0.1:8080/actuator/health`, портом 8080, интервалом 10 секунд, тайм-аутом 5000 мс и порогом 3. Включите мониторинг у устройства и проверки. После нескольких интервалов нажмите «Обновить». Ожидаемый статус — `UP`.

### Управление планировщиками

| Переменная | Назначение |
| --- | --- |
| `NW_MONITORING` | Опрос доступности и обработка триггеров |
| `NW_SNMP` | Обнаружение интерфейсов, сбор метрик и системных показателей |
| `NW_DELIVERY` | Обработка очереди уведомлений |

Для тестовой почты настройте правило Email. Mailpit принимает письма по адресу `mailpit:1025` и показывает их на [localhost:8026](http://localhost:8026). Для Telegram задайте `NETWATCH_NOTIFICATION_TELEGRAM_BOT_TOKEN` и настройте правило с идентификатором чата. До включения доставки проверьте получателей и очередь. Накопленные сообщения могут уйти сразу после запуска планировщика. После изменения переменных примените конфигурацию к `app` с тем же набором файлов Compose.

## Лаборатория

Полный стенд объединяет пять файлов в указанном порядке. Таблица показывает адреса действующей лаборатории с префиксом `172.30.242`.

| Файл | Сервисы и назначение |
| --- | --- |
| [compose.yaml](../compose.yaml) | PostgreSQL 17, адрес внутри сети `172.21.0.2:5432` |
| [compose.override.yaml](../compose.override.yaml) | Приложение и Mailpit |
| [compose.snmp.yaml](../compose.snmp.yaml) | `snmp-v3` на `172.30.242.3` и `snmp-v2c` на `172.30.242.4`, UDP 161 |
| [compose.debian.yaml](../compose.debian.yaml) | `debian-01` на `172.30.242.10` для ICMP, SSH и HTTP |
| [compose.switch.yaml](../compose.switch.yaml) | `core-switch-01` на `172.30.242.20`, имитация коммутатора с SNMPv2c |

Внешние тома `nw242_v2c_config`, `nw242_v2c_state`, `nw242_v3_config` и `nw242_v3_state` должны содержать конфигурацию и состояние агентов. [Инструкция по переносу](../SNMP-24.2.md) и [Prepare-Snmp.ps1](../Prepare-Snmp.ps1) рассчитаны на существующие исходные агенты. Пустые тома не заменяют эти данные. Устройства, правила и проверки хранятся в БД отдельно от конфигурации контейнеров.

Для профиля CISCO задайте `NETWATCH_SNMP_PROFILE_CISCO_COMMUNITY`. Профиль LINUX использует `NETWATCH_SNMP_PROFILE_LINUX_USERNAME`, `NETWATCH_SNMP_PROFILE_LINUX_AUTH_PASSWORD` и `NETWATCH_SNMP_PROFILE_LINUX_PRIV_PASSWORD`. Значения должны соответствовать агентам. Проверьте, что точные IP целей входят в `NETWATCH_PROBE_ALLOWED_HOSTS`.

При наличии всех данных для сборки или обновления образов в PowerShell выполните следующие команды. Для обычного запуска готового стенда используйте следующий раздел.

~~~powershell
$lab = @('-f','compose.yaml','-f','compose.override.yaml','-f','compose.snmp.yaml','-f','compose.debian.yaml','-f','compose.switch.yaml')
docker compose -p netwatch @lab config --services
docker compose -p netwatch @lab up -d --build --wait --wait-timeout 180
docker compose -p netwatch @lab ps
~~~

## Ansible

[deploy-netwatch.yml](../deploy-netwatch.yml) работает локально в Ubuntu под WSL 2. Требуются Ansible, доступ к Docker Desktop без sudo, локальные образы всех сервисов, `.env`, четыре тома агентов и два тома проекта — `netwatch_netwatch_pgdata` и `netwatch_netwatch_mail`.

Из корня проекта в Ubuntu сначала проверьте окружение, затем запустите стенд.

~~~bash
ansible-playbook -i localhost, deploy-netwatch.yml --check
ansible-playbook -i localhost, deploy-netwatch.yml
~~~

Предварительная проверка читает список томов и сравнивает состав проекта с семью ожидаемыми сервисами. Обычный запуск использует `--no-build --pull never`, ждёт готовности контейнеров и проверяет Actuator изнутри `app`. После изменения исходного кода сначала пересоберите образ. Playbook не устанавливает Docker и не импортирует данные.

## Остановка и диагностика

В исходном окне PowerShell для базового варианта используйте `docker compose @base stop`, для полной лаборатории — `docker compose -p netwatch @lab stop`. Массивы аргументов действуют в рамках текущего сеанса. Том с данными PostgreSQL сохраняется. Не добавляйте `-v` к `down`, если требуется сохранить данные.

| Симптом | Что проверить |
| --- | --- |
| Приложение не стартует | Для базового варианта выполните `docker compose @base logs --tail 80 app`. Проверьте подключение к БД и сообщения Flyway |
| Статус долго остаётся UNKNOWN | Проверьте планировщик, разрешённый адрес, активность устройства и проверки, время последнего опроса |
| Уведомления в очереди, попыток 0 | Проверьте `NW_DELIVERY` и индикатор планировщика на странице уведомлений |
| Ansible остановился до запуска | Проверьте `docker ps` из Ubuntu, наличие томов, локальных образов и пяти файлов Compose |

Для переноса существующей базы и создания резервной копии см. [инструкцию Docker](../DOCKER-24.md).
