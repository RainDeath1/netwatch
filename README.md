
# NetWatch

Network Infrastructure Monitoring System


## О проекте

NetWatch — система автоматизированного мониторинга
сетевой инфраструктуры, серверов и приложений.

Проект разработан для решения задач обнаружения
сетевых неисправностей, контроля доступности сервисов,
регистрации аварий и анализа состояния оборудования.

## Функциональность

- [ ] Управление оборудованием.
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
- [ ] REST API и Swagger.
- [ ] Авторизация и разграничение прав.
- [ ] Telegram и Email-уведомления.
- [ ] Экспорт отчётов PDF и Excel.
- [ ] Аудит действий пользователей.
- [ ] Автоматизированное тестирование.
- [ ] CI/CD.
- [ ] Развёртывание через Ansible.

## Технологический стек

### Используется

- Java 21.
- Spring Boot 4.2.0.
- Spring Data JPA.
- Spring MVC.
- Hibernate.
- PostgreSQL 17.
- Flyway.
- Thymeleaf.
- Lombok.
- Spring Boot Actuator.
- Gradle.
- Docker Compose.
- Git и GitHub.

### Планируется подключить

- Spring Security.
- SNMP4J.
- OpenAPI / Swagger.
- Bootstrap.
- Chart.js.
- JUnit и Mockito.
- RestAssured.
- Testcontainers.
- Cucumber и Selenide.
- GitHub Actions.
- Vagrant.
- Ansible.
- NGINX.

## Архитектура

Проект использует архитектуру модульного монолита.

Компоненты группируются по функциональным модулям
с применением подхода Package by Feature.

## Структура проекта

```text
netwatch/
├── docs/
├── gradle/
├── src/
│   ├── main/
│   │   ├── java/
│   │   └── resources/
│   │       ├── db/migration/
│   │       ├── static/
│   │       ├── templates/
│   │       └── application.yaml
│   └── test/
├── .env.example
├── .gitignore
├── build.gradle
├── compose.yaml
├── gradlew
├── gradlew.bat
├── settings.gradle
└── README.md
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

Для Windows PowerShell:

```powershell
Copy-Item .env.example .env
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
