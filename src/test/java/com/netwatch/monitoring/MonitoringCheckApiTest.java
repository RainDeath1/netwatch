
package com.netwatch.monitoring;

import com.netwatch.device.Device;
import com.netwatch.device.DeviceRepository;
import com.netwatch.device.DeviceType;

import com.netwatch.monitoring.repository.MonitoringCheckRepository;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@org.springframework.context.annotation.Import(com.netwatch.security.support.AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@Testcontainers
class MonitoringCheckApiTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_monitoring_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void configureDatabase(
            DynamicPropertyRegistry registry) {

        registry.add("spring.datasource.url",
                postgres::getJdbcUrl);

        registry.add("spring.datasource.username",
                postgres::getUsername);

        registry.add("spring.datasource.password",
                postgres::getPassword);

        registry.add("netwatch.scheduler.enabled",
                () -> false);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private MonitoringCheckRepository checkRepository;

    private Long deviceId;

    @BeforeEach
    void setUp() {

        checkRepository.deleteAll();
        deviceRepository.deleteAll();

        Device device = new Device();

        device.setName("Test-Server");
        device.setHost("192.168.56.10");
        device.setDeviceType(DeviceType.SERVER);
        device.setEnabled(true);

        deviceId = deviceRepository
                .saveAndFlush(device)
                .getId();
    }

    @Test
    void shouldCreateIcmpCheck() {

        createCheck("Ping", "ICMP", "")
                .then()
                .statusCode(201)
                .body("id", notNullValue())
                .body("checkType", equalTo("ICMP"))
                .body("status", equalTo("UNKNOWN"))
                .body("port", nullValue())
                .body("intervalSeconds", equalTo(60))
                .body("timeoutMs", equalTo(3000))
                .body("failureThreshold", equalTo(3))
                .body("enabled", equalTo(true));
    }

    @Test
    void shouldCreateTcpCheck() {

        createCheck("SSH", "TCP", ", \"port\": 22")
                .then()
                .statusCode(201)
                .body("checkType", equalTo("TCP"))
                .body("port", equalTo(22));
    }

    @Test
    void shouldResolveHttpPort() {

        createCheck(
                "Web",
                "HTTP",
                ", \"endpoint\": \"http://192.168.56.10/\""
        )
                .then()
                .statusCode(201)
                .body("port", equalTo(80));
    }

    @Test
    void shouldResolveHttpsPort() {

        createCheck(
                "Secure Web",
                "HTTP",
                ", \"endpoint\": \"https://192.168.56.10/\""
        )
                .then()
                .statusCode(201)
                .body("port", equalTo(443));
    }

    @Test
    void shouldResolveSnmpPort() {

        createCheck("SNMP", "SNMP", "")
                .then()
                .statusCode(201)
                .body("port", equalTo(161));
    }

    @Test
    void shouldRejectTcpWithoutPort() {

        createCheck("Invalid TCP", "TCP", "")
                .then()
                .statusCode(400)
                .body("detail",
                        equalTo("TCP check requires a port"))
                .body("$", not(hasKey("trace")));
    }

    @Test
    void shouldRejectIcmpWithPort() {

        createCheck("Invalid ICMP", "ICMP", ", \"port\": 22")
                .then()
                .statusCode(400)
                .body("$", not(hasKey("trace")));
    }

    @Test
    void shouldRejectHttpEndpointWithDifferentHost() {

        createCheck(
                "Invalid HTTP",
                "HTTP",
                ", \"endpoint\": \"http://192.168.56.20/\""
        )
                .then()
                .statusCode(400)
                .body("detail", equalTo(
                        "Endpoint host must match device host"
                ));
    }

    @Test
    void shouldRejectDuplicateCheck() {

        createCheck("Ping", "ICMP", "")
                .then()
                .statusCode(201);

        createCheck("Second Ping", "ICMP", "")
                .then()
                .statusCode(409)
                .body("detail",
                        equalTo("Monitoring check already exists"))
                .body("$", not(hasKey("trace")));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .when()
                .get("/api/checks")
                .then()
                .statusCode(200)
                .body("size()", equalTo(1));
    }

    @Test
    void shouldAllowDifferentTcpPorts() {

        createCheck("SSH", "TCP", ", \"port\": 22")
                .then()
                .statusCode(201);

        createCheck("Database", "TCP", ", \"port\": 5432")
                .then()
                .statusCode(201);
    }

    @Test
    void shouldUpdateCheck() {

        long checkId = createCheck("Ping", "ICMP", "")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");

        String request = """
                {
                    "deviceId": %d,
                    "name": "Updated Ping",
                    "checkType": "ICMP",
                    "intervalSeconds": 15,
                    "timeoutMs": 2000,
                    "failureThreshold": 2,
                    "enabled": false
                }
                """.formatted(deviceId);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .put("/api/checks/{id}", checkId)
                .then()
                .statusCode(200)
                .body("name", equalTo("Updated Ping"))
                .body("intervalSeconds", equalTo(15))
                .body("timeoutMs", equalTo(2000))
                .body("failureThreshold", equalTo(2))
                .body("enabled", equalTo(false));
    }

    @Test
    void shouldDeleteCheck() {

        long checkId = createCheck("Ping", "ICMP", "")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .when()
                .delete("/api/checks/{id}", checkId)
                .then()
                .statusCode(204);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .when()
                .get("/api/checks/{id}", checkId)
                .then()
                .statusCode(404);
    }

    private Response createCheck(
            String name,
            String type,
            String additionalFields) {

        String request = """
                {
                    "deviceId": %d,
                    "name": "%s",
                    "checkType": "%s"
                    %s
                }
                """.formatted(
                deviceId,
                name,
                type,
                additionalFields
        );

        return com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(request)
                .when()
                .post("/api/checks");
    }
}
