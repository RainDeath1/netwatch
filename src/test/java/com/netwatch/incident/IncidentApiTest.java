
package com.netwatch.incident;

import com.jayway.jsonpath.JsonPath;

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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment =
                SpringBootTest.WebEnvironment.RANDOM_PORT
)
@Testcontainers
class IncidentApiTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_incident_api_test")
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

        registry.add(
                "netwatch.scheduler.enabled",
                () -> false
        );
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient client =
            HttpClient.newHttpClient();

    private Long deviceId;
    private Long incidentId;

    @BeforeEach
    void setUp() {

        jdbcTemplate.update("DELETE FROM incidents");
        jdbcTemplate.update("DELETE FROM check_results");
        jdbcTemplate.update("DELETE FROM monitoring_checks");
        jdbcTemplate.update("DELETE FROM devices");

        deviceId = createDevice(
                "Test Server",
                "127.0.0.1"
        );

        Long secondDeviceId = createDevice(
                "Test Switch",
                "192.168.56.20"
        );

        Long checkId = createCheck(deviceId);

        Long secondCheckId =
                createCheck(secondDeviceId);

        incidentId = createIncident(
                checkId,
                "MAJOR",
                "OPEN"
        );

        createIncident(
                checkId,
                "MINOR",
                "RESOLVED"
        );

        createIncident(
                secondCheckId,
                "CRITICAL",
                "OPEN"
        );
    }

    @Test
    void shouldReturnAllIncidents() throws Exception {

        String body = get("/api/incidents", 200);

        assertEquals(
                3,
                (Integer) JsonPath.read(body, "$.length()")
        );
    }

    @Test
    void shouldFilterOpenIncidents() throws Exception {

        String body = get(
                "/api/incidents?status=OPEN",
                200
        );

        assertEquals(
                2,
                (Integer) JsonPath.read(body, "$.length()")
        );

        assertEquals(
                "OPEN",
                JsonPath.read(body, "$[0].status")
        );

        assertEquals(
                "OPEN",
                JsonPath.read(body, "$[1].status")
        );
    }

    @Test
    void shouldFilterBySeverity() throws Exception {

        String body = get(
                "/api/incidents?severity=CRITICAL",
                200
        );

        assertEquals(
                1,
                (Integer) JsonPath.read(body, "$.length()")
        );

        assertEquals(
                "CRITICAL",
                JsonPath.read(body, "$[0].severity")
        );
    }

    @Test
    void shouldCombineFilters() throws Exception {

        String body = get(
                "/api/incidents?status=OPEN&deviceId="
                        + deviceId,
                200
        );

        assertEquals(
                1,
                (Integer) JsonPath.read(body, "$.length()")
        );

        Number returnedId =
                JsonPath.read(body, "$[0].deviceId");

        assertEquals(
                deviceId.longValue(),
                returnedId.longValue()
        );
    }

    @Test
    void shouldFindIncidentById() throws Exception {

        String body = get(
                "/api/incidents/" + incidentId,
                200
        );

        Number returnedId =
                JsonPath.read(body, "$.id");

        assertEquals(
                incidentId.longValue(),
                returnedId.longValue()
        );

        assertEquals(
                "Test Server",
                JsonPath.read(body, "$.deviceName")
        );

        assertNotNull(
                JsonPath.read(body, "$.openedAt")
        );

        assertNull(
                JsonPath.read(body, "$.resolvedAt")
        );
    }

    @Test
    void shouldReturnNotFound() throws Exception {

        get("/api/incidents/999999", 404);
    }

    @Test
    void shouldSupportPagination() throws Exception {

        String first = get(
                "/api/incidents?limit=1&offset=0",
                200
        );

        String second = get(
                "/api/incidents?limit=1&offset=1",
                200
        );

        assertEquals(
                1,
                (Integer) JsonPath.read(first, "$.length()")
        );

        assertEquals(
                1,
                (Integer) JsonPath.read(second, "$.length()")
        );

        Number firstId =
                JsonPath.read(first, "$[0].id");

        Number secondId =
                JsonPath.read(second, "$[0].id");

        assertNotEquals(
                firstId.longValue(),
                secondId.longValue()
        );
    }

    @Test
    void shouldRejectInvalidPagination() throws Exception {

        get("/api/incidents?limit=0", 400);
        get("/api/incidents?limit=501", 400);
        get("/api/incidents?offset=-1", 400);
    }

    private String get(
            String path,
            int expectedStatus) throws Exception {

        HttpRequest request =
                HttpRequest.newBuilder()
                        .uri(URI.create(
                                "http://127.0.0.1:"
                                        + port + path
                        ))
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build();

        HttpResponse<String> response =
                client.send(
                        request,
                        HttpResponse.BodyHandlers.ofString()
                );

        assertEquals(
                expectedStatus,
                response.statusCode(),
                response.body()
        );

        return response.body();
    }

    private Long createDevice(
            String name,
            String host) {

        return jdbcTemplate.queryForObject(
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
                name,
                host
        );
    }

    private Long createCheck(Long deviceId) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO monitoring_checks (
                    device_id,
                    name,
                    check_type,
                    port,
                    enabled
                )
                VALUES (?, 'TCP Test', 'TCP', 8080, TRUE)
                RETURNING id
                """,
                Long.class,
                deviceId
        );
    }

    private Long createIncident(
            Long checkId,
            String severity,
            String status) {

        return jdbcTemplate.queryForObject(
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
                    'Test incident',
                    'Connection timeout',
                    ?,
                    ?,
                    CURRENT_TIMESTAMP - INTERVAL '1 minute',
                    CASE
                        WHEN ? = 'RESOLVED'
                        THEN CURRENT_TIMESTAMP
                        ELSE NULL
                    END
                )
                RETURNING id
                """,
                Long.class,
                checkId,
                severity,
                status,
                status
        );
    }
}
