
package com.netwatch.device;

import com.netwatch.security.support.AuthenticatedApiTestSupport;

import io.restassured.http.ContentType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.netwatch.security.support.AuthenticatedApiTestSupport.given;
import static org.hamcrest.Matchers.*;

@Import(AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.security.bootstrap.enabled=false"
        }
)
@Testcontainers
class DeviceApiTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_api_test")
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
    private DeviceRepository deviceRepository;

    @BeforeEach
    void cleanDatabase() {

        deviceRepository.deleteAll();
    }

    @Test
    void shouldCreateDevice() {

        given(port)
                .contentType(ContentType.JSON)
                .body(deviceJson(
                        "Debian-01",
                        "SERVER",
                        true
                ))
                .when()
                .post("/api/devices")
                .then()
                .statusCode(201)
                .header(
                        "Location",
                        startsWith("/api/devices/")
                )
                .body("id", notNullValue())
                .body("name", equalTo("Debian-01"))
                .body("deviceType", equalTo("SERVER"))
                .body("enabled", equalTo(true));
    }

    @Test
    void shouldGetAllDevices() {

        createDevice(
                "Debian-01",
                "SERVER",
                true
        );

        createDevice(
                "Router-01",
                "ROUTER",
                true
        );

        given(port)
                .when()
                .get("/api/devices")
                .then()
                .statusCode(200)
                .body("size()", equalTo(2))
                .body(
                        "name",
                        hasItems(
                                "Debian-01",
                                "Router-01"
                        )
                );
    }

    @Test
    void shouldGetDeviceById() {

        long id = createDevice(
                "Switch-01",
                "SWITCH",
                true
        );

        given(port)
                .when()
                .get("/api/devices/{id}", id)
                .then()
                .statusCode(200)
                .body("name", equalTo("Switch-01"))
                .body("deviceType", equalTo("SWITCH"));
    }

    @Test
    void shouldUpdateDevice() {

        long id = createDevice(
                "Debian-01",
                "SERVER",
                true
        );

        given(port)
                .contentType(ContentType.JSON)
                .body(deviceJson(
                        "Debian-Updated",
                        "VIRTUAL_MACHINE",
                        false
                ))
                .when()
                .put("/api/devices/{id}", id)
                .then()
                .statusCode(200)
                .body(
                        "name",
                        equalTo("Debian-Updated")
                )
                .body(
                        "deviceType",
                        equalTo("VIRTUAL_MACHINE")
                )
                .body("enabled", equalTo(false));
    }

    @Test
    void shouldDeleteDevice() {

        long id = createDevice(
                "Router-01",
                "ROUTER",
                true
        );

        given(port)
                .when()
                .delete("/api/devices/{id}", id)
                .then()
                .statusCode(204);

        given(port)
                .when()
                .get("/api/devices/{id}", id)
                .then()
                .statusCode(404);
    }

    @Test
    void shouldReturnNotFound() {

        given(port)
                .when()
                .get("/api/devices/999999")
                .then()
                .statusCode(404)
                .body("status", equalTo(404))
                .body(
                        "detail",
                        equalTo(
                                "Device not found with id: 999999"
                        )
                );
    }

    @Test
    void shouldRejectInvalidDevice() {

        String invalidJson = """
                {
                    "name": "",
                    "host": "",
                    "deviceType": "SERVER"
                }
                """;

        given(port)
                .contentType(ContentType.JSON)
                .body(invalidJson)
                .when()
                .post("/api/devices")
                .then()
                .statusCode(400)
                .body("errors.name", notNullValue())
                .body("errors.host", notNullValue());
    }

    @Test
    void shouldFilterDevices() {

        createDevice(
                "Debian-01",
                "SERVER",
                true
        );

        createDevice(
                "Debian-02",
                "SERVER",
                false
        );

        createDevice(
                "Router-01",
                "ROUTER",
                true
        );

        given(port)
                .queryParam("name", "debian")
                .queryParam("deviceType", "SERVER")
                .queryParam("enabled", true)
                .when()
                .get("/api/devices")
                .then()
                .statusCode(200)
                .body("size()", equalTo(1))
                .body("[0].name", equalTo("Debian-01"));
    }

    private long createDevice(
            String name,
            String type,
            boolean enabled) {

        return given(port)
                .contentType(ContentType.JSON)
                .body(deviceJson(
                        name,
                        type,
                        enabled
                ))
                .when()
                .post("/api/devices")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
    }

    private String deviceJson(
            String name,
            String type,
            boolean enabled) {

        return """
                {
                    "name": "%s",
                    "host": "192.168.56.10",
                    "deviceType": "%s",
                    "enabled": %s
                }
                """.formatted(
                name,
                type,
                enabled
        );
    }
}
