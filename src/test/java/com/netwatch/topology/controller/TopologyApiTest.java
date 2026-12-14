package com.netwatch.topology.controller;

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
                "netwatch.notification.scheduler.enabled=false",
                "netwatch.topology.max-metric-age-seconds=180"
        }
)
@Testcontainers
class TopologyApiTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_topology_api_test")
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

    private Long routerId;

    private Long switchId;

    private Long routerInterfaceId;

    private Long switchInterfaceId;

    @BeforeEach
    void setUp() {

        routerId = createDevice(
                "Router",
                "192.168.56.1",
                "ROUTER"
        );

        switchId = createDevice(
                "Switch",
                "192.168.56.2",
                "SWITCH"
        );

        routerInterfaceId = createInterface(
                routerId,
                1,
                "ge-0/0/0"
        );

        switchInterfaceId = createInterface(
                switchId,
                1,
                "Gi1/0/1"
        );
    }

    @Test
    void shouldCreateNetworkLink() {

        Response response = create(defaultBody());

        response.then()

                .statusCode(201)

                .body("name",
                        equalTo("Core Uplink"))

                .body("linkType",
                        equalTo("FIBER"))

                .body("sourceInterfaceName",
                        equalTo("ge-0/0/0"))

                .body("targetInterfaceName",
                        equalTo("Gi1/0/1"))

                .body("sourceOperStatus",
                        equalTo("UP"))

                .body("targetOperStatus",
                        equalTo("UP"));

        assertEquals(
                routerId.longValue(),

                response.jsonPath()
                        .getLong("sourceDeviceId")
        );

        assertEquals(
                switchId.longValue(),

                response.jsonPath()
                        .getLong("targetDeviceId")
        );
    }

    @Test
    void shouldReturnCompleteTopology() {

        Long linkId = createDefaultLink();

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .when()

                .get("/api/topology")

                .then()

                .statusCode(200)

                .body("nodes.id",
                        hasItem(routerId.intValue()))

                .body("nodes.id",
                        hasItem(switchId.intValue()))

                .body("links.id",
                        hasItem(linkId.intValue()))

                .body("generatedAt",
                        notNullValue());
    }

    @Test
    void shouldFilterLinksByDevice() {

        Long linkId = createDefaultLink();

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .queryParam("deviceId", routerId)

                .when()

                .get("/api/topology/links")

                .then()

                .statusCode(200)

                .body("size()", equalTo(1))

                .body("[0].id",
                        equalTo(linkId.intValue()));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .queryParam("deviceId", switchId)

                .when()

                .get("/api/topology/links")

                .then()

                .statusCode(200)

                .body("size()", equalTo(1))

                .body("[0].id",
                        equalTo(linkId.intValue()));
    }

    @Test
    void shouldUpdateNetworkLink() {

        Long linkId = createDefaultLink();

        String updatedBody = body(
                "Updated Uplink",
                "ETHERNET",
                routerId,
                switchId,
                routerInterfaceId,
                switchInterfaceId
        );

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .contentType(ContentType.JSON)

                .body(updatedBody)

                .when()

                .put("/api/topology/links/{id}", linkId)

                .then()

                .statusCode(200)

                .body("id",
                        equalTo(linkId.intValue()))

                .body("name",
                        equalTo("Updated Uplink"))

                .body("linkType",
                        equalTo("ETHERNET"));
    }

    @Test
    void shouldDeleteNetworkLink() {

        Long linkId = createDefaultLink();

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .when()

                .delete("/api/topology/links/{id}", linkId)

                .then()

                .statusCode(204);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .when()

                .get("/api/topology/links/{id}", linkId)

                .then()

                .statusCode(404);
    }

    @Test
    void shouldRejectMissingDevice() {

        create(
                body(
                        "Invalid Link",
                        "FIBER",
                        routerId,
                        999999999L,
                        routerInterfaceId,
                        switchInterfaceId
                )
        ).then().statusCode(404);
    }

    @Test
    void shouldRejectInterfaceFromAnotherDevice() {

        create(
                body(
                        "Invalid Interface",
                        "ETHERNET",
                        routerId,
                        switchId,
                        switchInterfaceId,
                        routerInterfaceId
                )
        ).then().statusCode(400);
    }

    @Test
    void shouldRejectSelfLink() {

        create(
                body(
                        "Self Link",
                        "ETHERNET",
                        routerId,
                        routerId,
                        routerInterfaceId,
                        routerInterfaceId
                )
        ).then().statusCode(400);
    }

    @Test
    void shouldRejectDuplicateInBothDirections() {

        createDefaultLink();

        create(defaultBody())

                .then()

                .statusCode(409);

        create(
                body(
                        "Reverse Duplicate",
                        "FIBER",
                        switchId,
                        routerId,
                        switchInterfaceId,
                        routerInterfaceId
                )

        ).then().statusCode(409);
    }

    @Test
    void shouldAllowParallelLinks() {

        Long firstLinkId = createDefaultLink();

        Long secondRouterInterface =
                createInterface(
                        routerId,
                        2,
                        "ge-0/0/1"
                );

        Long secondSwitchInterface =
                createInterface(
                        switchId,
                        2,
                        "Gi1/0/2"
                );

        Response response = create(
                body(
                        "Backup Uplink",
                        "FIBER",
                        routerId,
                        switchId,
                        secondRouterInterface,
                        secondSwitchInterface
                )
        );

        response.then().statusCode(201);

        Long secondLinkId = response.jsonPath()
                .getLong("id");

        assertNotEquals(
                firstLinkId,
                secondLinkId
        );
    }

    @Test
    void shouldRejectInvalidLinkType() {

        create(
                body(
                        "Invalid Link Type",
                        "INVALID",
                        routerId,
                        switchId,
                        routerInterfaceId,
                        switchInterfaceId
                )
        ).then().statusCode(400);
    }

    private Response create(String requestBody) {

        return com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .contentType(ContentType.JSON)

                .body(requestBody)

                .when()

                .post("/api/topology/links");
    }

    private Long createDefaultLink() {

        return create(defaultBody())

                .then()

                .statusCode(201)

                .extract()

                .jsonPath()

                .getLong("id");
    }

    private String defaultBody() {

        return body(
                "Core Uplink",
                "FIBER",
                routerId,
                switchId,
                routerInterfaceId,
                switchInterfaceId
        );
    }

    private String body(
            String name,
            String type,
            Long sourceDevice,
            Long targetDevice,
            Long sourceInterface,
            Long targetInterface) {

        return """
                {
                    "name": "%s",
                    "linkType": "%s",
                    "sourceDeviceId": %d,
                    "targetDeviceId": %d,
                    "sourceInterfaceId": %d,
                    "targetInterfaceId": %d
                }
                """.formatted(

                name,

                type,

                sourceDevice,

                targetDevice,

                sourceInterface,

                targetInterface
        );
    }

    private Long createDevice(
            String name,
            String host,
            String type) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO devices (
                    name,
                    host,
                    device_type,
                    enabled
                )
                VALUES (?, ?, ?, TRUE)
                RETURNING id
                """,

                Long.class,

                name + " " + UUID.randomUUID(),

                host,

                type
        );
    }

    private Long createInterface(
            Long deviceId,
            int index,
            String name) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO network_interfaces (
                    device_id,
                    interface_index,
                    name,
                    speed_bps,
                    admin_status,
                    oper_status,
                    last_polled_at
                )
                VALUES (
                    ?, ?, ?, 1000000000,
                    'UP', 'UP', clock_timestamp()
                )
                RETURNING id
                """,

                Long.class,

                deviceId,

                index,

                name
        );
    }

    @Test
    void shouldReturnUpLinkStatus() {

        Long linkId = createDefaultLink();

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .when()

                .get("/api/topology/links/{id}", linkId)

                .then()

                .statusCode(200)

                .body("status", equalTo("UP"))

                .body("sourceDeviceEnabled", equalTo(true))

                .body("targetDeviceEnabled", equalTo(true));
    }


    @Test
    void shouldRejectLldpDiscoveryForSameCheck() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("sourceCheckId", 14)
                .queryParam("targetCheckId", 14)
                .queryParam("linkType", "FIBER")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(400);
    }

    @Test
    void shouldReturnNotFoundForMissingLldpCheck() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("sourceCheckId", Long.MAX_VALUE)
                .queryParam("targetCheckId", 15)
                .queryParam("linkType", "FIBER")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(404);
    }

    @Test
    void shouldRejectUnsupportedLldpLinkType() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("sourceCheckId", 14)
                .queryParam("targetCheckId", 15)
                .queryParam("linkType", "INVALID")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(400);
    }


    @Test
    void shouldReturnDownAfterInterfaceFailure() {

        Long linkId = createDefaultLink();

        jdbcTemplate.update(
                """
                UPDATE network_interfaces
    
                SET oper_status = 'DOWN',
                    last_polled_at = clock_timestamp()
    
                WHERE id = ?
                """,

                switchInterfaceId
        );

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .when()

                .get("/api/topology/links/{id}", linkId)

                .then()

                .statusCode(200)

                .body("status", equalTo("DOWN"))

                .body("targetOperStatus", equalTo("DOWN"));
    }

    @Test
    void shouldReturnUnknownForExpiredInterfaceData() {

        Long linkId = createDefaultLink();

        jdbcTemplate.update(
                """
                UPDATE network_interfaces
    
                SET last_polled_at =
                    clock_timestamp() - INTERVAL '1 hour'
    
                WHERE id = ?
                """,

                routerInterfaceId
        );

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .when()

                .get("/api/topology/links/{id}", linkId)

                .then()

                .statusCode(200)

                .body("status", equalTo("UNKNOWN"));
    }

    @Test
    void shouldReturnDisabledWhenDeviceIsDisabled() {

        Long linkId = createDefaultLink();

        jdbcTemplate.update(
                """
                UPDATE devices
    
                SET enabled = FALSE
    
                WHERE id = ?
                """,

                switchId
        );

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)

                .port(port)

                .when()

                .get("/api/topology/links/{id}", linkId)

                .then()

                .statusCode(200)

                .body("status", equalTo("DISABLED"))

                .body("targetDeviceEnabled", equalTo(false));
    }


    @Test
    void shouldReturnRcaAnalysis() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .when()
                .get("/api/topology/rca")
                .then()
                .statusCode(200)
                .body("windowSeconds", equalTo(60))
                .body("analyzedAt", notNullValue())
                .body("groups", notNullValue());
    }

    @Test
    void shouldRejectInvalidRcaWindow() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("windowSeconds", 0)
                .when()
                .get("/api/topology/rca")
                .then()
                .statusCode(400);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("windowSeconds", 3601)
                .when()
                .get("/api/topology/rca")
                .then()
                .statusCode(400);
    }


    @Test
    void shouldReturnFreshLinkUtilization() {
        Long linkId = createDefaultLink();
        Instant collectedAt = Instant.now().minusSeconds(10);

        saveTraffic(routerId, routerInterfaceId, collectedAt,
                "240000000", "650000000", "24", "65");
        saveTraffic(switchId, switchInterfaceId, collectedAt,
                "650000000", "240000000", "65", "24");

        Response response = getUtilization(linkId);
        response.then()
                .statusCode(200)
                .body("status", equalTo("UP"))
                .body("source.fresh", equalTo(true))
                .body("target.fresh", equalTo(true))
                .body("source.collectedAt", notNullValue())
                .body("target.collectedAt", notNullValue());

        assertEquals(240000000.0, response.jsonPath().getDouble("source.inBps"), 0.0001);
        assertEquals(650000000.0, response.jsonPath().getDouble("source.outBps"), 0.0001);
        assertEquals(650000000.0, response.jsonPath().getDouble("target.inBps"), 0.0001);
        assertEquals(240000000.0, response.jsonPath().getDouble("target.outBps"), 0.0001);
        assertEquals(24.0, response.jsonPath().getDouble("source.inUtilization"), 0.0001);
        assertEquals(65.0, response.jsonPath().getDouble("source.outUtilization"), 0.0001);
        assertEquals(65.0, response.jsonPath().getDouble("target.inUtilization"), 0.0001);
        assertEquals(24.0, response.jsonPath().getDouble("target.outUtilization"), 0.0001);
    }

    @Test
    void shouldReturnNullWithoutTrafficMetrics() {
        Long linkId = createDefaultLink();

        getUtilization(linkId).then()
                .statusCode(200)
                .body("source.fresh", equalTo(false))
                .body("target.fresh", equalTo(false))
                .body("source.inBps", nullValue())
                .body("source.outBps", nullValue())
                .body("source.inUtilization", nullValue())
                .body("source.outUtilization", nullValue())
                .body("target.inBps", nullValue())
                .body("target.outBps", nullValue())
                .body("target.inUtilization", nullValue())
                .body("target.outUtilization", nullValue())
                .body("source.collectedAt", nullValue())
                .body("target.collectedAt", nullValue());
    }

    @Test
    void shouldIgnoreExpiredTrafficMetrics() {
        Long linkId = createDefaultLink();

        saveTraffic(routerId, routerInterfaceId,
                Instant.now().minusSeconds(600),
                "100000000", "200000000", "10", "20");
        saveTraffic(switchId, switchInterfaceId,
                Instant.now().minusSeconds(10),
                "200000000", "100000000", "20", "10");

        getUtilization(linkId).then()
                .statusCode(200)
                .body("source.fresh", equalTo(false))
                .body("source.inBps", nullValue())
                .body("source.outBps", nullValue())
                .body("source.inUtilization", nullValue())
                .body("source.outUtilization", nullValue())
                .body("source.collectedAt", notNullValue())
                .body("target.fresh", equalTo(true))
                .body("target.inBps", notNullValue());
    }

    @Test
    void shouldNotMixDifferentCollectionCycles() {
        Long linkId = createDefaultLink();
        Instant now = Instant.now();

        saveTraffic(routerId, routerInterfaceId,
                now.minusSeconds(60),
                "100000000", "200000000", "10", "20");
        saveTrafficMetric(routerId, routerInterfaceId,
                "interface.in.octets", "50000", "bytes",
                now.minusSeconds(10));

        getUtilization(linkId).then()
                .statusCode(200)
                .body("source.fresh", equalTo(true))
                .body("source.inBps", nullValue())
                .body("source.outBps", nullValue())
                .body("source.inUtilization", nullValue())
                .body("source.outUtilization", nullValue());
    }

    @Test
    void shouldPreserveActualZeroTraffic() {
        Long linkId = createDefaultLink();

        saveTraffic(routerId, routerInterfaceId,
                Instant.now().minusSeconds(10),
                "0", "0", "0", "0");

        Response response = getUtilization(linkId);
        response.then()
                .statusCode(200)
                .body("source.fresh", equalTo(true));

        assertEquals(0.0, response.jsonPath().getDouble("source.inBps"), 0.0001);
        assertEquals(0.0, response.jsonPath().getDouble("source.outBps"), 0.0001);
        assertEquals(0.0, response.jsonPath().getDouble("source.inUtilization"), 0.0001);
        assertEquals(0.0, response.jsonPath().getDouble("source.outUtilization"), 0.0001);
    }

    @Test
    void shouldReturnNotFoundForMissingUtilizationLink() {
        getUtilization(Long.MAX_VALUE).then().statusCode(404);
    }

    private Response getUtilization(Long linkId) {
        return com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .when()
                .get("/api/topology/links/{id}/utilization", linkId);
    }

    private void saveTraffic(
            Long deviceId,
            Long interfaceId,
            Instant collectedAt,
            String inBps,
            String outBps,
            String inUtilization,
            String outUtilization) {

        saveTrafficMetric(deviceId, interfaceId,
                "interface.in.bps", inBps, "bps", collectedAt);
        saveTrafficMetric(deviceId, interfaceId,
                "interface.out.bps", outBps, "bps", collectedAt);
        saveTrafficMetric(deviceId, interfaceId,
                "interface.in.utilization", inUtilization, "%", collectedAt);
        saveTrafficMetric(deviceId, interfaceId,
                "interface.out.utilization", outUtilization, "%", collectedAt);
    }

    private void saveTrafficMetric(
            Long deviceId,
            Long interfaceId,
            String metricName,
            String value,
            String unit,
            Instant collectedAt) {

        jdbcTemplate.update(
                """
                INSERT INTO metrics (
                    device_id,
                    interface_id,
                    metric_name,
                    metric_value,
                    unit,
                    collected_at
                )
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                deviceId,
                interfaceId,
                metricName,
                new BigDecimal(value),
                unit,
                OffsetDateTime.ofInstant(collectedAt, ZoneOffset.UTC)
        );
    }
}
