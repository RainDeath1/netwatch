
# NetWatch — Тестирование

## 1. Общая информация

Тестирование проекта NetWatch направлено на проверку
корректности бизнес-логики, взаимодействия с базой
данных и работы REST API.

## 2. Инструменты тестирования

| Инструмент | Назначение |
|---|---|
| JUnit | Модульное тестирование |
| Mockito | Имитация зависимостей |
| Testcontainers | Интеграционное тестирование |
| PostgreSQL | Проверка взаимодействия с реальной БД |
| RestAssured | Тестирование REST API |
| Gradle | Запуск тестов и формирование отчётов |

## 3. Структура тестов

```text
src/test/java/com/netwatch/
└── device/
    ├── DeviceServiceTest.java
    ├── DeviceIntegrationTest.java
    └── DeviceApiTest.java
```

## 4. Модульное тестирование

Класс: DeviceServiceTest.

Используются JUnit и Mockito.

Репозиторий заменяется mock-объектом.
Подключение к реальной базе данных не требуется.

| Тест | Результат |
|---|---|
| shouldCreateDevice | PASSED |
| shouldEnableDeviceByDefault | PASSED |
| shouldFindDeviceById | PASSED |
| shouldThrowExceptionWhenDeviceNotFound | PASSED |
| shouldUpdateDevice | PASSED |
| shouldDeleteDevice | PASSED |
| shouldThrowExceptionWhenDeviceInUse | PASSED |

Всего: 7 тестов.

## 5. Интеграционное тестирование

Класс: DeviceIntegrationTest.

Используются Spring Boot Test, Testcontainers
и PostgreSQL 17.

Для тестирования создаётся отдельный временный
контейнер PostgreSQL.

Основная база данных приложения не затрагивается.

| Тест | Результат |
|---|---|
| shouldApplyFlywayMigrations | PASSED |
| shouldSaveDeviceToDatabase | PASSED |
| shouldFilterDevices | PASSED |
| shouldPreventDeletingDeviceWithChecks | PASSED |

Всего: 4 теста.

## 6. Тестирование REST API

Класс: DeviceApiTest.

Используются RestAssured и Testcontainers.

Приложение запускается на случайном свободном порту
и взаимодействует с отдельной тестовой базой данных.

| Тест | HTTP-код | Результат |
|---|---|---|
| shouldCreateDevice | 201 | PASSED |
| shouldGetAllDevices | 200 | PASSED |
| shouldGetDeviceById | 200 | PASSED |
| shouldUpdateDevice | 200 | PASSED |
| shouldDeleteDevice | 204, 404 | PASSED |
| shouldReturnNotFound | 404 | PASSED |
| shouldRejectInvalidDevice | 400 | PASSED |
| shouldFilterDevices | 200 | PASSED |

Всего: 8 тестов.

## 7. Запуск тестов

Для интеграционного тестирования необходим
запущенный Docker Engine.

### Модульные тесты

```powershell
.\gradlew.bat test --tests "com.netwatch.device.DeviceServiceTest"
```

### Интеграционные тесты

```powershell
.\gradlew.bat test --tests "com.netwatch.device.DeviceIntegrationTest"
```

### REST API

```powershell
.\gradlew.bat test --tests "com.netwatch.device.DeviceApiTest"
```

### Все тесты модуля Device

```powershell
.\gradlew.bat test --tests "com.netwatch.device.*"
```

### Отчёт тестирования

```powershell
Invoke-Item .\build\reports\tests\test\index.html
```

## 8. Результаты тестирования

Дата: 06.12.2026.

| Показатель | Значение |
|---|---|
| Модульные тесты | 7 |
| Интеграционные тесты | 4 |
| REST API тесты | 8 |
| Всего тестов | 19 |
| Успешно | 19 |
| Ошибок | 0 |
| Пропущено | 0 |
| Успешность | 100% |
| Продолжительность | 20.231 s |

Все автоматизированные тесты модуля Device
успешно выполнены.

## 9. Дальнейшее тестирование

- [ ] Тестирование настроек мониторинга.
- [ ] Тестирование ICMP.
- [ ] Тестирование TCP.
- [ ] Тестирование HTTP/HTTPS.
- [ ] Тестирование SNMP.
- [ ] Тестирование многопоточности.
- [ ] Тестирование регистрации аварий.
- [ ] Тестирование восстановления сервисов.
- [ ] Тестирование расчёта SLA.
- [ ] Тестирование Spring Security.
- [ ] Тестирование уведомлений.
- [ ] BDD-тестирование через Cucumber.
- [ ] UI-тестирование через Selenide.
- [ ] Тестирование развёртывания.
