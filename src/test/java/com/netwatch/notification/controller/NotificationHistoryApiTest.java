
package com.netwatch.notification.controller;

import io.restassured.response.Response;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@org.springframework.context.annotation.Import(com.netwatch.security.support.AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.metrics.scheduler.enabled=false",
                "netwatch.discovery.scheduler.enabled=false",
                "netwatch.system-metrics.scheduler.enabled=false",
                "netwatch.trigger.scheduler.enabled=false",
                "netwatch.notification.scheduler.enabled=false"
        }
)
@Testcontainers
class NotificationHistoryApiTest {

    private static final String BASE_URL =
            "/api/notifications/history";

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_notification_history_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void configureDatabase(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.datasource.url",
                postgres::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                postgres::getUsername
        );

        registry.add(
                "spring.datasource.password",
                postgres::getPassword
        );
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long deviceId;

    private Long checkId;

    private Long incidentId;

    private Long emailSettingId;

    private Long telegramSettingId;

    private Long emailProblemId;

    private Long telegramProblemId;

    @BeforeEach
    void setUp() {

        jdbcTemplate.update(
                "DELETE FROM notification_history"
        );

        jdbcTemplate.update(
                "DELETE FROM notification_settings"
        );

        jdbcTemplate.update(
                "DELETE FROM incidents"
        );

        deviceId = jdbcTemplate.queryForObject(
                """
                INSERT INTO devices (
                    name,
                    host,
                    device_type,
                    enabled
                )
                VALUES (?, ?, 'SERVER', TRUE)
                RETURNING id
                """,
                Long.class,

                "Notification Server " + UUID.randomUUID(),

                "192.168.56.10"
        );

        checkId = jdbcTemplate.queryForObject(
                """
                INSERT INTO monitoring_checks (
                    device_id,
                    name,
                    check_type,
                    port,
                    interval_seconds,
                    timeout_ms,
                    failure_threshold,
                    enabled,
                    status
                )
                VALUES (
                    ?,
                    'SSH Check',
                    'TCP',
                    22,
                    60,
                    3000,
                    3,
                    TRUE,
                    'DOWN'
                )
                RETURNING id
                """,
                Long.class,
                deviceId
        );

        emailSettingId = createSetting(
                "EMAIL",
                "noc@example.test"
        );

        telegramSettingId = createSetting(
                "TELEGRAM",
                "123456789"
        );

        incidentId = openIncident();

        resolveIncident(incidentId);

        emailProblemId = findNotificationId(
                emailSettingId,
                "PROBLEM"
        );

        telegramProblemId = findNotificationId(
                telegramSettingId,
                "PROBLEM"
        );

        jdbcTemplate.update(
                """
                UPDATE notification_history

                SET status = 'SENT',

                    attempt_count = 1,

                    last_attempt_at = clock_timestamp(),

                    sent_at = clock_timestamp()

                WHERE id = ?
                """,
                emailProblemId
        );

        jdbcTemplate.update(
                """
                UPDATE notification_history

                SET status = 'FAILED',

                    attempt_count = 3,

                    last_attempt_at = clock_timestamp(),

                    error_message = 'Telegram unavailable'

                WHERE id = ?
                """,
                telegramProblemId
        );
    }

    @Test
    void shouldFindNotificationById() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL + "/" + emailProblemId)

                .then()
                .statusCode(200)
                .body("id", notNullValue())
                .body("channel", equalTo("EMAIL"))
                .body("recipient",
                        equalTo("noc@example.test"))
                .body("eventType", equalTo("PROBLEM"))
                .body("status", equalTo("SENT"))
                .body("attemptCount", equalTo(1))
                .body("sentAt", notNullValue())
                .body("createdAt", notNullValue())
                .body("message",
                        containsString("SSH unavailable"));
    }

    @Test
    void shouldReturnNotificationHistory() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(4))
                .body("channel",
                        hasItems("EMAIL", "TELEGRAM"))
                .body("eventType",
                        hasItems("PROBLEM", "RECOVERY"))
                .body("status",
                        hasItems("SENT", "FAILED", "PENDING"));
    }

    @Test
    void shouldFilterByIncidentId() {

        Long anotherIncidentId = openIncident();

        resolveIncident(anotherIncidentId);

        List<Long> incidentIds = com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("incidentId", incidentId)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(4))
                .extract()
                .jsonPath()
                .getList("incidentId", Long.class);

        assertTrue(
                incidentIds.stream()
                        .allMatch(incidentId::equals)
        );

        assertFalse(
                incidentIds.contains(anotherIncidentId)
        );
    }

    @Test
    void shouldFilterBySettingId() {

        List<Long> settingIds = com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("settingId", emailSettingId)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(2))
                .body("channel",
                        everyItem(equalTo("EMAIL")))
                .extract()
                .jsonPath()
                .getList("settingId", Long.class);

        assertTrue(
                settingIds.stream()
                        .allMatch(emailSettingId::equals)
        );
    }

    @Test
    void shouldFilterByChannel() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("channel", "TELEGRAM")

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(2))
                .body("channel",
                        everyItem(equalTo("TELEGRAM")));
    }

    @Test
    void shouldFilterByStatus() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("status", "FAILED")

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].status", equalTo("FAILED"))
                .body("[0].attemptCount", equalTo(3))
                .body("[0].errorMessage",
                        equalTo("Telegram unavailable"));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("status", "SENT")

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(1));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("status", "PENDING")

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(2));
    }

    @Test
    void shouldFilterByEventType() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("eventType", "RECOVERY")

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(2))
                .body("eventType",
                        everyItem(equalTo("RECOVERY")));
    }

    @Test
    void shouldCombineFilters() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("incidentId", incidentId)
                .queryParam("settingId", emailSettingId)
                .queryParam("channel", "EMAIL")
                .queryParam("status", "PENDING")
                .queryParam("eventType", "RECOVERY")

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].channel", equalTo("EMAIL"))
                .body("[0].status", equalTo("PENDING"))
                .body("[0].eventType",
                        equalTo("RECOVERY"));
    }

    @Test
    void shouldPaginateHistory() {

        jdbcTemplate.update(
                """
                UPDATE notification_history

                SET created_at =
                    TIMESTAMPTZ '2026-01-01 00:00:00+00'

                WHERE incident_id = ?
                """,
                incidentId
        );

        List<Long> expectedIds = jdbcTemplate.queryForList(
                """
                SELECT id
                FROM notification_history
                WHERE incident_id = ?
                ORDER BY created_at DESC, id DESC
                """,
                Long.class,
                incidentId
        );

        List<Long> firstPage = com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("incidentId", incidentId)
                .queryParam("limit", 2)
                .queryParam("offset", 0)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(2))
                .extract()
                .jsonPath()
                .getList("id", Long.class);

        List<Long> secondPage = com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("incidentId", incidentId)
                .queryParam("limit", 2)
                .queryParam("offset", 2)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(2))
                .extract()
                .jsonPath()
                .getList("id", Long.class);

        assertEquals(
                expectedIds.subList(0, 2),
                firstPage
        );

        assertEquals(
                expectedIds.subList(2, 4),
                secondPage
        );
    }

    @Test
    void shouldReturnNotFoundForMissingNotification() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL + "/999999999")

                .then()
                .statusCode(404);
    }

    @Test
    void shouldRejectInvalidPagination() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("limit", 0)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(400);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("limit", 501)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(400);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("offset", -1)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(400);
    }

    @Test
    void shouldNotExposeInternalClaimFields() {

        Long recoveryId = findNotificationId(
                emailSettingId,
                "RECOVERY"
        );

        UUID token = UUID.randomUUID();

        jdbcTemplate.update(
                """
                UPDATE notification_history

                SET status = 'PROCESSING',

                    attempt_count = 1,

                    claim_token = ?,

                    locked_until = clock_timestamp()
                        + INTERVAL '120 seconds',

                    last_attempt_at = clock_timestamp()

                WHERE id = ?
                """,

                token,

                recoveryId
        );

        Response response = com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL + "/" + recoveryId);

        response.then()
                .statusCode(200)
                .body("status", equalTo("PROCESSING"));

        String body = response.asString();

        assertFalse(
                body.contains("\"claimToken\"")
        );

        assertFalse(
                body.contains("\"lockedUntil\"")
        );

        assertFalse(
                body.contains(token.toString())
        );
    }

    private Long createSetting(
            String channel,
            String recipient) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO notification_settings (
                    name,
                    channel,
                    recipient,
                    min_severity,
                    enabled,
                    notify_on_recovery
                )
                VALUES (?, ?, ?, 'MAJOR', TRUE, TRUE)
                RETURNING id
                """,
                Long.class,

                channel + " Test Setting",

                channel,

                recipient
        );
    }

    private Long openIncident() {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO incidents (
                    check_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at
                )
                VALUES (
                    ?,
                    'SSH unavailable',
                    'Connection refused',
                    'MAJOR',
                    'OPEN',
                    clock_timestamp()
                )
                RETURNING id
                """,
                Long.class,
                checkId
        );
    }

    private void resolveIncident(Long id) {

        jdbcTemplate.update(
                """
                UPDATE incidents

                SET status = 'RESOLVED',

                    resolved_at = GREATEST(
                        clock_timestamp(),
                        opened_at
                    )

                WHERE id = ?
                """,
                id
        );
    }

    private Long findNotificationId(
            Long settingId,
            String eventType) {

        return jdbcTemplate.queryForObject(
                """
                SELECT id
                FROM notification_history

                WHERE incident_id = ?

                  AND setting_id = ?

                  AND event_type = ?
                """,
                Long.class,

                incidentId,

                settingId,

                eventType
        );
    }
}
