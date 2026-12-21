# NetWatch 24.0 • Локальный запуск в Docker Desktop

## Переход с IDEA

1. Останови приложение в IDEA или прерви bootRun через Ctrl+C. Оставь Docker Desktop включённым.
2. Распакуй содержимое ZIP в корень существующего проекта рядом с compose.yaml. Проверь, что .dockerignore на месте. Если у тебя уже есть одноимённые файлы, сравни версии перед заменой.
3. Работай в той же папке и с тем же именем проекта Compose, что и раньше. Оставь прежний DB_PASSWORD в .env. Если Compose запускался с -p, укажи то же имя во всех командах. Файл compose.override.yaml дополняет существующий compose.yaml с PostgreSQL 17. По умолчанию приложение подключается к postgres на порту 5432, с Windows база остаётся доступной на 5434.
4. Для существующей базы проверь имя тома и при необходимости сделай резервную копию перед запуском Flyway. Команды для работающего контейнера из твоего compose.yaml

~~~powershell
docker inspect netwatch-postgres --format '{{range .Mounts}}{{println .Name .Destination}}{{end}}'
docker exec netwatch-postgres pg_dump -U netwatch -d netwatch_db -Fc -f /tmp/netwatch-before-docker.dump
docker cp netwatch-postgres:/tmp/netwatch-before-docker.dump ..\netwatch-before-docker.dump
~~~

Сохрани копию вне Git. Если pg_dump завершился с ошибкой, устрани её до продолжения.

## Запуск

~~~powershell
docker compose config --quiet
docker compose config --services
docker compose up -d --build
docker compose ps
Invoke-RestMethod http://localhost:8080/actuator/health
~~~

Ожидаются postgres, mailpit и app. Если в списке нет app, проверь имя файла и переменную COMPOSE_FILE. После запуска дождись healthy у app. При старте загружаются образы, Gradle и зависимости. В контейнере создаётся bootJar из src/main. Тесты запускаются отдельно. При ошибках смотри docker compose logs --tail 100 app. Удали секреты из вывода перед отправкой.

Открой http://localhost:8080/login и войди со старой учётной записью. Сверь устройства и историю аварий. Если данные пропали, останови app и проверь, что используется прежний том. Не инициализируй нового пользователя поверх неизвестной базы. Встроенный Mailpit на http://localhost:8026 хранит тестовые письма отдельно от прежнего Mailpit на 8025.

## Включение опроса

На первом запуске планировщики выключены. Проверь адреса до их включения. В контейнере 127.0.0.1 означает сам NetWatch. HTTP на 8080 и TCP на 8080 указывают на приложение. Тестовая проверка №13 должна остаться на рабочем порту до следующего эксперимента.

Проверка PostgreSQL на 127.0.0.1 и порту 5434 и лабораторные SNMP-проверки на 1161 и 1162 требуют перенастройки. На время пробы отключи их в интерфейсе, предварительно записав текущие значения. Для постоянной работы нужны отдельные доступные адреса целей и точные разрешения в netwatch.probe.allowed-hosts. Исходное ограничение 127.0.0.1/32 сохранено. Адрес подключения JDBC и адрес TCP-проверки настраиваются отдельно.

Для первого теста включи только опрос и триггеры в текущем окне PowerShell.

~~~powershell
$env:NW_MONITORING = 'true'
docker compose up -d app
~~~

После проверки активных аварий и очереди уведомлений можно включить отправку. Учти, что накопленные задания могут уйти реальным адресатам. Почта идёт в локальный Mailpit, Telegram использует NETWATCH_NOTIFICATION_TELEGRAM_BOT_TOKEN из .env.

~~~powershell
$env:NW_DELIVERY = 'true'
docker compose up -d app
~~~

Для постоянной работы добавь NW_MONITORING=true и NW_DELIVERY=true в локальный .env. NW_SNMP=true включает планировщики обнаружения и сбора метрик после перенастройки адресов. Переменные NETWATCH_SNMP_PROFILE_LINUX_USERNAME, NETWATCH_SNMP_PROFILE_LINUX_AUTH_PASSWORD, NETWATCH_SNMP_PROFILE_LINUX_PRIV_PASSWORD и NETWATCH_SNMP_PROFILE_CISCO_COMMUNITY должны быть доступны Compose. Скрипт start-netwatch.ps1 внутри контейнера не запускается. Не коммить .env.

## Только для новой пустой БД

Добавь в .env NW_CREATE_ADMIN=true и NW_ADMIN_PASSWORD с уникальным паролем длиной от 12 символов и до 72 байт. Выполни docker compose up -d app. После первого входа под admin убери обе переменные и пересоздай приложение командой docker compose up -d --force-recreate app. Для существующего администратора оставь bootstrap выключенным.

## Возврат в IDEA

~~~powershell
docker compose stop app mailpit
docker compose up -d postgres
~~~

Теперь можно запускать NetWatch из IDEA. Если твой стартовый скрипт вызывает docker compose up -d без имени сервиса, он снова поднимет app. Для запуска только базы используй docker compose up -d postgres. Для сохранения базы избегай docker compose down -v.
