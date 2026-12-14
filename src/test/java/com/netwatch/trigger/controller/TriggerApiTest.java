
package com.netwatch.trigger.controller;

import io.restassured.http.ContentType;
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

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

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
                "netwatch.trigger.scheduler.enabled=false"
        }
)
@Testcontainers
class TriggerApiTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_trigger_api_test")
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

    private static final AtomicInteger sequence =
            new AtomicInteger(10);

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long deviceId;

    @BeforeEach
    void setUp() {

        deviceId = createDevice();
    }

    @Test
    void shouldCreateSystemTrigger() {

        createTrigger(request())

                .then()
                .statusCode(201)
                .body("id", notNullValue())
                .body("name", equalTo("CPU High"))
                .body("metricName",
                        equalTo("system.cpu.utilization"))
                .body("comparisonOperator", equalTo("GT"))
                .body("severity", equalTo("MAJOR"))
                .body("state", equalTo("NORMAL"))
                .body("enabled", equalTo(true))
                .body("breachCount", equalTo(0))
                .body("recoveryCount", equalTo(0))
                .body("interfaceId", nullValue());
    }

    @Test
    void shouldCreateInterfaceTrigger() {

        Long interfaceId = createInterface(deviceId);

        Map<String, Object> body = request();

        body.put("interfaceId", interfaceId);

        body.put(
                "metricName",
                "interface.in.utilization"
        );

        body.put("name", "Interface High");

        createTrigger(body)

                .then()
                .statusCode(201)
                .body("interfaceId", notNullValue())
                .body("metricName",
                        equalTo("interface.in.utilization"))
                .body("state", equalTo("NORMAL"));
    }

    @Test
    void shouldFindTriggerById() {

        Long id = createAndGetId(request());

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get("/api/triggers/" + id)

                .then()
                .statusCode(200)
                .body("name", equalTo("CPU High"))
                .body("state", equalTo("NORMAL"));
    }

    @Test
    void shouldFilterTriggersByDevice() {

        createAndGetId(request());

        Map<String, Object> second = request();

        second.put("name", "CPU Critical");

        createAndGetId(second);

        Map<String, Object> another = request();

        another.put("deviceId", createDevice());

        createAndGetId(another);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("deviceId", deviceId)

                .when()
                .get("/api/triggers")

                .then()
                .statusCode(200)
                .body("size()", equalTo(2));
    }

    @Test
    void shouldReturnNotFoundForMissingTrigger() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get("/api/triggers/999999999")

                .then()
                .statusCode(404);
    }

    @Test
    void shouldRejectInvalidRecoveryThreshold() {

        Map<String, Object> body = request();

        body.put("thresholdValue", 80);
        body.put("recoveryValue", 90);

        createTrigger(body)
                .then()
                .statusCode(400);
    }

    @Test
    void shouldRejectInvalidSampleCount() {

        Map<String, Object> body = request();

        body.put("requiredSamples", 0);

        createTrigger(body)
                .then()
                .statusCode(400);
    }

    @Test
    void shouldRejectMissingDevice() {

        Map<String, Object> body = request();

        body.put("deviceId", 999999999L);

        createTrigger(body)
                .then()
                .statusCode(404);
    }

    @Test
    void shouldRejectInterfaceFromAnotherDevice() {

        Long anotherDevice = createDevice();

        Long interfaceId =
                createInterface(anotherDevice);

        Map<String, Object> body = request();

        body.put("interfaceId", interfaceId);

        body.put(
                "metricName",
                "interface.in.utilization"
        );

        createTrigger(body)
                .then()
                .statusCode(400);
    }

    @Test
    void shouldUpdateTriggerConfiguration() {

        Long id = createAndGetId(request());

        Map<String, Object> body = request();

        body.put("name", "CPU Critical");
        body.put("thresholdValue", 95);
        body.put("recoveryValue", 85);
        body.put("severity", "CRITICAL");
        body.put("requiredSamples", 5);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(body)

                .when()
                .put("/api/triggers/" + id)

                .then()
                .statusCode(200)
                .body("name", equalTo("CPU Critical"))
                .body("severity", equalTo("CRITICAL"))
                .body("requiredSamples", equalTo(5))
                .body("state", equalTo("NORMAL"));

        BigDecimal threshold =
                jdbcTemplate.queryForObject(
                        """
                        SELECT threshold_value
                        FROM metric_triggers
                        WHERE id = ?
                        """,
                        BigDecimal.class,
                        id
                );

        assertNotNull(threshold);

        assertEquals(
                0,
                BigDecimal.valueOf(95)
                        .compareTo(threshold)
        );
    }

    @Test
    void shouldRejectChangingTriggerTarget() {

        Long id = createAndGetId(request());

        Map<String, Object> body = request();

        body.put(
                "metricName",
                "system.memory.utilization"
        );

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(body)

                .when()
                .put("/api/triggers/" + id)

                .then()
                .statusCode(400);
    }

    @Test
    void shouldResolveIncidentWhenTriggerIsDisabled() {

        Long id = createAndGetId(request());

        Long incidentId = createOpenIncident(id);

        jdbcTemplate.update(
                """
                UPDATE metric_triggers
                SET state = 'PROBLEM',
                    last_value = 95,
                    recovery_count = 1
                WHERE id = ?
                """,
                id
        );

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("enabled", false)

                .when()
                .put("/api/triggers/" + id + "/enabled")

                .then()
                .statusCode(200)
                .body("enabled", equalTo(false))
                .body("state", equalTo("NORMAL"))
                .body("breachCount", equalTo(0))
                .body("recoveryCount", equalTo(0))
                .body("lastValue", nullValue());

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get("/api/incidents/" + incidentId)

                .then()
                .statusCode(200)
                .body("status", equalTo("RESOLVED"))
                .body("sourceType", equalTo("TRIGGER"))
                .body("resolvedAt", notNullValue());

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("enabled", true)

                .when()
                .put("/api/triggers/" + id + "/enabled")

                .then()
                .statusCode(200)
                .body("enabled", equalTo(true))
                .body("state", equalTo("NORMAL"));
    }

    @Test
    void shouldFilterIncidentsByTriggerId() {

        Long firstTrigger =
                createAndGetId(request());

        Map<String, Object> second = request();

        second.put("name", "Another Trigger");

        Long secondTrigger =
                createAndGetId(second);

        createOpenIncident(firstTrigger);
        createOpenIncident(secondTrigger);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("triggerId", firstTrigger)
                .queryParam("sourceType", "TRIGGER")
                .queryParam("status", "OPEN")

                .when()
                .get("/api/incidents")

                .then()
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].sourceType", equalTo("TRIGGER"))
                .body("[0].checkId", nullValue())
                .body("[0].triggerName", equalTo("CPU High"));
    }

    private Map<String, Object> request() {

        Map<String, Object> body =
                new LinkedHashMap<>();

        body.put("deviceId", deviceId);
        body.put("interfaceId", null);
        body.put("name", "CPU High");
        body.put("description", "API test trigger");

        body.put(
                "metricName",
                "system.cpu.utilization"
        );

        body.put("comparisonOperator", "GT");
        body.put("thresholdValue", 80);
        body.put("recoveryValue", 70);
        body.put("severity", "MAJOR");
        body.put("requiredSamples", 3);
        body.put("recoverySamples", 2);
        body.put("enabled", true);

        return body;
    }

    private Response createTrigger(
            Map<String, Object> body) {

        return com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(body)

                .when()
                .post("/api/triggers");
    }

    private Long createAndGetId(
            Map<String, Object> body) {

        return createTrigger(body)
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
    }

    private Long createDevice() {

        int number = sequence.incrementAndGet();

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
                "Trigger API Server " + number,
                "192.168.56." + number
        );
    }

    private Long createInterface(Long device) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO network_interfaces (
                    device_id,
                    interface_index,
                    name
                )
                VALUES (?, 1, 'eth0')
                RETURNING id
                """,
                Long.class,
                device
        );
    }

    private Long createOpenIncident(Long triggerId) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO incidents (
                    trigger_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at
                )
                VALUES (
                    ?,
                    'Metric trigger: CPU High',
                    'CPU threshold exceeded',
                    'MAJOR',
                    'OPEN',
                    clock_timestamp()
                )
                RETURNING id
                """,
                Long.class,
                triggerId
        );
    }
}
