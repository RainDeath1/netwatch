
# NetWatch

Network Infrastructure Monitoring System

## О проекте

NetWatch — система автоматизированного мониторинга
сетевой инфраструктуры, серверов и приложений.

Проект разработан для решения задач обнаружения
сетевых неисправностей, контроля доступности сервисов,
регистрации аварий и анализа состояния оборудования.

## Функциональность

- [x] Управление оборудованием.
- [x] CRUD-операции.
- [x] Поиск и динамическая фильтрация оборудования.
- [x] Валидация входящих данных.
- [x] Централизованная обработка исключений.
- [x] REST API и Swagger (модуль Device).
- [ ] Управление настройками мониторинга.
- [ ] ICMP-мониторинг.
- [ ] TCP-мониторинг.
- [ ] HTTP/HTTPS-мониторинг.
- [ ] SNMP-мониторинг.
- [ ] Многопоточный автоматический опрос.
- [ ] Автоматическая регистрация аварий.
- [ ] Автоматическое закрытие аварий.
- [ ] Сбор метрик и статистики.
- [ ] Визуализация сетевой топологии.
- [ ] Расчёт доступности и SLA.
- [ ] Веб-интерфейс.
- [ ] Авторизация и разграничение прав.
- [ ] Telegram и Email-уведомления.
- [ ] Экспорт отчётов PDF и Excel.
- [ ] Аудит действий пользователей.
- [x] Автоматизированное тестирование модуля Device.
- [ ] Автоматизированное тестирование всей системы.
- [ ] CI/CD.
- [ ] Развёртывание через Ansible.
-
- [ ] TimescaleDB и оптимизация хранения метрик.
- [ ] Batch Insert и Retention Policy.
- [ ] Virtual Threads.
- [ ] Apache Kafka.
- [ ] RabbitMQ.
- [ ] Redis.
- [ ] Active–Active.
- [ ] Собственный NetWatch Agent.
- [ ] OSHI и GraalVM.
- [ ] Heartbeat.
- [ ] Мониторинг Docker.
- [ ] Мониторинг Kubernetes.
- [ ] Автоматическое обнаружение объектов.
- [ ] Корреляция аварий и RCA.
- [ ] Автоматическое восстановление через Ansible.
- [ ] Monitoring as Code.
- [ ] Шаблоны и теги оборудования.
- [ ] Резервное копирование и восстановление.
- [ ] Нагрузочное тестирование JMeter.


## Технологический стек

### Backend

- Java 21.
- Spring Boot 4.2.0.
- Spring Data JPA.
- Spring MVC.
- Hibernate.
- Spring Boot Actuator.
- OpenAPI / Swagger.
- Thymeleaf.

### База данных

- PostgreSQL 17.
- Flyway.
- JDBC.

### Тестирование

- JUnit.
- Mockito.
- Testcontainers.
- RestAssured.

### Сборка и инфраструктура

- Gradle.
- Docker.
- Docker Compose.
- Git.
- GitHub.

### Планируется подключить

- Spring Security.
- SNMP4J.
- Bootstrap.
- Chart.js.
- Cucumber.
- Selenide.
- GitHub Actions.
- Vagrant.
- VirtualBox.
- Ansible.
- NGINX.

## Архитектура

Проект использует архитектуру модульного монолита.

Компоненты группируются по функциональным модулям
с применением подхода Package by Feature.

Основные архитектурные принципы:

- Layered Architecture.
- Dependency Injection.
- Repository Pattern.
- DTO Pattern.
- Separation of Concerns.
- SOLID.

## Структура проекта

```text
netwatch/
├── docs/
│   ├── requirements.md
│   ├── architecture.md
│   ├── database.md
│   ├── deployment.md
│   └── testing.md
├── gradle/
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/netwatch/
│   │   │       ├── common/
│   │   │       │   └── exception/
│   │   │       ├── device/
│   │   │       │   ├── dto/
│   │   │       │   ├── Device.java
│   │   │       │   ├── DeviceController.java
│   │   │       │   ├── DeviceRepository.java
│   │   │       │   ├── DeviceService.java
│   │   │       │   ├── DeviceSpecification.java
│   │   │       │   └── DeviceType.java
│   │   │       └── NetwatchApplication.java
│   │   └── resources/
│   │       ├── db/migration/
│   │       ├── static/
│   │       ├── templates/
│   │       └── application.yaml
│   └── test/
│       └── java/com/netwatch/
│           ├── device/
│           │   ├── DeviceServiceTest.java
│           │   ├── DeviceIntegrationTest.java
│           │   └── DeviceApiTest.java
│           └── NetwatchApplicationTests.java
├── .env.example
├── .gitignore
├── build.gradle
├── compose.yaml
├── gradlew
├── gradlew.bat
├── settings.gradle
└── README.md
```

## REST API

### Управление оборудованием

| Метод | Endpoint | Назначение |
|---|---|---|
| GET | /api/devices | Получение списка устройств |
| GET | /api/devices/{id} | Получение устройства по ID |
| POST | /api/devices | Создание устройства |
| PUT | /api/devices/{id} | Обновление устройства |
| DELETE | /api/devices/{id} | Удаление устройства |

### Поиск и фильтрация

Поддерживаются следующие параметры:

- name — поиск по названию.
- deviceType — фильтрация по типу оборудования.
- enabled — фильтрация по активности мониторинга.

Пример комбинированной фильтрации:

```text
GET /api/devices?deviceType=SERVER&enabled=true
```

### Документация API

Swagger UI:

http://localhost:8080/swagger-ui/index.html

OpenAPI JSON:

http://localhost:8080/v3/api-docs

## База данных

В качестве основной базы данных используется PostgreSQL 17.

Управление структурой базы данных осуществляется
через Flyway.

Первоначальная структура содержит:

- 13 прикладных таблиц.
- 1 служебную таблицу Flyway.
- 13 успешно применённых миграций.
- 3 предварительно созданные роли пользователей.

Hibernate работает в режиме ddl-auto: validate.

## Тестирование

### Результаты тестирования модуля Device

Дата тестирования: 06.12.2026.

| Тип тестирования | Тестов | Ошибок |
|---|---:|---:|
| JUnit / Mockito | 7 | 0 |
| Testcontainers / PostgreSQL | 4 | 0 |
| RestAssured | 8 | 0 |
| Всего | 19 | 0 |

- Успешно выполнено: 19.
- Пропущено: 0.
- Успешность: 100%.
- Продолжительность: 20.231 секунды.

Интеграционные тесты выполняются в отдельных
временных контейнерах PostgreSQL.

Основная база данных приложения не затрагивается.

### Запуск тестов модуля Device

Windows:

```powershell
.\gradlew.bat test --tests "com.netwatch.device.*"
```

Linux:

```bash
./gradlew test --tests "com.netwatch.device.*"
```

Для интеграционных тестов необходим работающий Docker.

Отчёт тестирования:

```text
build/reports/tests/test/index.html
```

## Локальный запуск

### Требования

- JDK 21.
- Docker.
- Docker Compose.
- Git.

### Клонирование репозитория

```bash
git clone https://github.com/RainDeath1/netwatch.git
cd netwatch
```

### Настройка окружения

Создать файл .env на основе .env.example
и указать пароль PostgreSQL.

Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

Linux:

```bash
cp .env.example .env
```

### Запуск базы данных

```bash
docker compose up -d
docker compose ps
```

### Запуск приложения

Windows:

```powershell
.\gradlew.bat bootRun
```

Linux:

```bash
./gradlew bootRun
```

### Проверка доступности

http://localhost:8080/actuator/health

Ожидаемый результат содержит:

```json
{
  "status": "UP"
}
```

### Остановка базы данных

```bash
docker compose stop
```

Данные PostgreSQL сохраняются в Docker Volume.

## Документация

- [Техническое задание](docs/requirements.md)
- [Архитектура](docs/architecture.md)
- [База данных](docs/database.md)
- [Развёртывание](docs/deployment.md)
- [Тестирование](docs/testing.md)

## Безопасность

Разработка и тестирование выполняются
в изолированной тестовой инфраструктуре.

Конфиденциальные данные, пароли, токены
и параметры производственной инфраструктуры
не публикуются в репозитории.

На текущем этапе REST API предназначен
для локального использования.

Аутентификация и разграничение прав доступа
будут реализованы через Spring Security.



