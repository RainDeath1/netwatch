
package com.netwatch.sla.controller;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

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

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@org.springframework.context.annotation.Import(com.netwatch.security.support.AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(
        webEnvironment =
                SpringBootTest.WebEnvironment.RANDOM_PORT,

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
class SlaApiTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_sla_api_test")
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

    private final Instant start =
            Instant.parse("2026-12-01T00:00:00Z");

    private final Instant end =
            start.plusSeconds(600);

    @BeforeEach
    void setUp() {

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

                "SLA API Test " + UUID.randomUUID(),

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
                    'SSH SLA Check',
                    'TCP',
                    22,
                    60,
                    3000,
                    3,
                    TRUE,
                    'UP'
                )
                RETURNING id
                """,

                Long.class,

                deviceId
        );
    }

    @Test
    void shouldCalculateCompleteSlaReport() {

        createObservation(-60, "UP");

        createObservation(60, "DOWN");

        createObservation(180, "UNKNOWN");

        createObservation(300, "UP");

        createIncident(60, 180);

        Response response = report(
                checkId,
                start,
                end,
                "99.9"
        );

        response.then()
                .statusCode(200)
                .body("checkName",
                        equalTo("SSH SLA Check"))
                .body("checkType", equalTo("TCP"))
                .body("intervalSeconds", equalTo(60))
                .body("maxSampleAgeSeconds", equalTo(120))
                .body("incidents.outageCount", equalTo(1))
                .body("reliability.completedOutageCount",
                        equalTo(1))
                .body("target.status",
                        equalTo("BREACHED"));

        assertEquals(
                checkId.longValue(),
                response.jsonPath().getLong("checkId")
        );

        assertEquals(
                180.0,
                response.jsonPath()
                        .getDouble("coverage.uptimeSeconds"),
                0.0001
        );

        assertEquals(
                120.0,
                response.jsonPath()
                        .getDouble("coverage.downtimeSeconds"),
                0.0001
        );

        assertEquals(
                120.0,
                response.jsonPath()
                        .getDouble("coverage.unknownSeconds"),
                0.0001
        );

        assertEquals(
                180.0,
                response.jsonPath()
                        .getDouble("coverage.noDataSeconds"),
                0.0001
        );

        assertEquals(
                60.0,
                response.jsonPath()
                        .getDouble("coverage.availabilityPercent"),
                0.0001
        );

        assertEquals(
                50.0,
                response.jsonPath()
                        .getDouble("coverage.coveragePercent"),
                0.0001
        );

        assertEquals(
                120.0,
                response.jsonPath()
                        .getDouble("incidents.recordedDowntimeSeconds"),
                0.0001
        );

        assertEquals(
                120.0,
                response.jsonPath()
                        .getDouble("reliability.mttrSeconds"),
                0.0001
        );
    }

    @Test
    void shouldReturnInsufficientDataWithoutObservations() {

        Response response = report(
                checkId,
                start,
                end,
                null
        );

        response.then()
                .statusCode(200)
                .body("target.status",
                        equalTo("INSUFFICIENT_DATA"))
                .body("coverage.availabilityPercent",
                        nullValue())
                .body("reliability.mttrSeconds",
                        nullValue())
                .body("reliability.mtbfSeconds",
                        nullValue());

        assertEquals(
                0.0,
                response.jsonPath()
                        .getDouble("coverage.coveragePercent"),
                0.0001
        );

        assertEquals(
                600.0,
                response.jsonPath()
                        .getDouble("coverage.noDataSeconds"),
                0.0001
        );

        assertEquals(
                99.9,
                response.jsonPath()
                        .getDouble("target.targetPercent"),
                0.0001
        );
    }

    @Test
    void shouldReturnMetForFullAvailability() {

        createObservation(0, "UP");

        createObservation(120, "UP");

        createObservation(240, "UP");

        createObservation(360, "UP");

        createObservation(480, "UP");

        Response response = report(
                checkId,
                start,
                end,
                "99.99"
        );

        response.then()
                .statusCode(200)
                .body("target.status", equalTo("MET"));

        assertEquals(
                100.0,
                response.jsonPath()
                        .getDouble("coverage.availabilityPercent"),
                0.0001
        );

        assertEquals(
                100.0,
                response.jsonPath()
                        .getDouble("coverage.coveragePercent"),
                0.0001
        );
    }

    @Test
    void shouldReturnNotFoundForMissingCheck() {

        report(
                999999999L,
                start,
                end,
                "99.9"
        ).then().statusCode(404);
    }

    @Test
    void shouldRejectInvalidReportingPeriod() {

        report(
                checkId,
                end,
                start,
                "99.9"
        ).then().statusCode(400);

        report(
                checkId,
                start,
                start,
                "99.9"
        ).then().statusCode(400);
    }

    @Test
    void shouldRejectFutureReportingPeriod() {

        Instant now = Instant.now();

        report(
                checkId,
                now.minusSeconds(60),
                now.plusSeconds(600),
                "99.9"
        ).then().statusCode(400);
    }

    @Test
    void shouldRejectReportingPeriodOver31Days() {

        report(
                checkId,
                start.minusSeconds(32L * 86400),
                start,
                "99.9"
        ).then().statusCode(400);
    }

    @Test
    void shouldRejectInvalidSlaTarget() {

        report(
                checkId,
                start,
                end,
                "0"
        ).then().statusCode(400);

        report(
                checkId,
                start,
                end,
                "101"
        ).then().statusCode(400);

        report(
                checkId,
                start,
                end,
                "-1"
        ).then().statusCode(400);
    }

    private Response report(
            Long targetCheckId,
            Instant from,
            Instant to,
            String target) {

        RequestSpecification request = com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .queryParam("from", from.toString())

                .queryParam("to", to.toString());

        if (target != null) {

            request.queryParam("target", target);
        }

        return request

                .when()

                .get(
                        "/api/sla/checks/{id}",
                        targetCheckId
                );
    }

    private void createObservation(
            long seconds,
            String status) {

        jdbcTemplate.update(
                """
                INSERT INTO check_results (
                    check_id,
                    status,
                    response_time_ms,
                    error_message,
                    checked_at
                )
                VALUES (?, ?, ?, ?, ?)
                """,

                checkId,

                status,

                "UP".equals(status) ? 10 : null,

                "UP".equals(status)
                        ? null
                        : "Laboratory failure",

                OffsetDateTime.ofInstant(
                        start.plusSeconds(seconds),
                        ZoneOffset.UTC
                )
        );
    }

    private void createIncident(
            long openedSeconds,
            long resolvedSeconds) {

        jdbcTemplate.update(
                """
                INSERT INTO incidents (
                    check_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at,
                    resolved_at
                )
                VALUES (
                    ?,
                    'SLA API Test Incident',
                    'Laboratory outage',
                    'MAJOR',
                    'RESOLVED',
                    ?,
                    ?
                )
                """,

                checkId,

                OffsetDateTime.ofInstant(
                        start.plusSeconds(openedSeconds),
                        ZoneOffset.UTC
                ),

                OffsetDateTime.ofInstant(
                        start.plusSeconds(resolvedSeconds),
                        ZoneOffset.UTC
                )
        );
    }
}
