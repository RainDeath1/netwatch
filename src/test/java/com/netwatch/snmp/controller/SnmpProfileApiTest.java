
package com.netwatch.snmp.controller;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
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
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@Testcontainers
class SnmpProfileApiTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_snmp_api_test")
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

    @Autowired
    private SnmpProfileRepository repository;

    private final HttpClient client =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();

    private Long deviceId;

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
                "SNMP API Test Server",
                "127.0.0.1"
        );
    }

    @AfterEach
    void cleanUp() {

        if (deviceId != null) {

            jdbcTemplate.update(
                    "DELETE FROM devices WHERE id = ?",
                    deviceId
            );
        }
    }

    @Test
    void shouldCreateAndReadProfile() throws Exception {

        HttpResponse<String> created = put(
                deviceId,
                """
                {
                    "version": "V3",
                    "credentialKey": "LINUX",
                    "enabled": true
                }
                """
        );

        assertEquals(200, created.statusCode(), created.body());

        HttpResponse<String> response = get(deviceId);

        assertEquals(200, response.statusCode(), response.body());

        String body = response.body().replaceAll("\\s+", "");

        assertTrue(body.contains("\"version\":\"V3\""));
        assertTrue(body.contains("\"credentialKey\":\"LINUX\""));
        assertTrue(body.contains("\"enabled\":true"));

        SnmpProfile profile = repository
                .findByDeviceId(deviceId)
                .orElseThrow();

        assertEquals(SnmpVersion.V3, profile.version());
        assertEquals("LINUX", profile.credentialKey());
        assertTrue(profile.enabled());
    }

    @Test
    void shouldUpdateExistingProfile() throws Exception {

        assertEquals(
                200,
                put(deviceId, """
                {
                    "version": "V2C",
                    "credentialKey": "CISCO",
                    "enabled": true
                }
                """).statusCode()
        );

        Long originalId = repository
                .findByDeviceId(deviceId)
                .orElseThrow()
                .id();

        HttpResponse<String> updated = put(
                deviceId,
                """
                {
                    "version": "V3",
                    "credentialKey": "CISCO_SECURE",
                    "enabled": false
                }
                """
        );

        assertEquals(200, updated.statusCode(), updated.body());

        SnmpProfile profile = repository
                .findByDeviceId(deviceId)
                .orElseThrow();

        assertEquals(originalId, profile.id());
        assertEquals(SnmpVersion.V3, profile.version());
        assertEquals("CISCO_SECURE", profile.credentialKey());
        assertFalse(profile.enabled());
    }

    @Test
    void shouldReturn404ForMissingProfile() throws Exception {

        assertEquals(
                404,
                get(deviceId).statusCode()
        );
    }

    @Test
    void shouldReturn404ForMissingDevice() throws Exception {

        long missingId = Long.MAX_VALUE;

        assertEquals(
                404,
                get(missingId).statusCode()
        );

        assertEquals(
                404,
                put(missingId, """
                {
                    "version": "V3",
                    "credentialKey": "LINUX",
                    "enabled": true
                }
                """).statusCode()
        );
    }

    @Test
    void shouldRejectInvalidCredentialKey() throws Exception {

        HttpResponse<String> response = put(
                deviceId,
                """
                {
                    "version": "V3",
                    "credentialKey": "invalid key",
                    "enabled": true
                }
                """
        );

        assertEquals(400, response.statusCode(), response.body());

        assertTrue(
                repository.findByDeviceId(deviceId).isEmpty()
        );
    }

    @Test
    void shouldRejectMissingVersion() throws Exception {

        HttpResponse<String> response = put(
                deviceId,
                """
                {
                    "credentialKey": "LINUX",
                    "enabled": true
                }
                """
        );

        assertEquals(400, response.statusCode(), response.body());

        assertTrue(
                repository.findByDeviceId(deviceId).isEmpty()
        );
    }

    @Test
    void shouldRejectMissingEnabledFlag() throws Exception {

        HttpResponse<String> response = put(
                deviceId,
                """
                {
                    "version": "V3",
                    "credentialKey": "LINUX"
                }
                """
        );

        assertEquals(400, response.statusCode(), response.body());

        assertTrue(
                repository.findByDeviceId(deviceId).isEmpty()
        );
    }

    @Test
    void shouldDeleteProfile() throws Exception {

        assertEquals(
                200,
                put(deviceId, """
                {
                    "version": "V3",
                    "credentialKey": "LINUX",
                    "enabled": true
                }
                """).statusCode()
        );

        assertEquals(
                204,
                delete(deviceId).statusCode()
        );

        assertEquals(
                404,
                get(deviceId).statusCode()
        );

        assertTrue(
                repository.findByDeviceId(deviceId).isEmpty()
        );

        assertEquals(
                404,
                delete(deviceId).statusCode()
        );
    }

    private URI uri(Long id) {

        return URI.create(
                "http://127.0.0.1:"
                        + port
                        + "/api/devices/"
                        + id
                        + "/snmp-profile"
        );
    }

    private HttpResponse<String> get(Long id)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri(id))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> put(
            Long id,
            String body) throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri(id))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body))
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> delete(Long id)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri(id))
                .timeout(Duration.ofSeconds(10))
                .DELETE()
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }
}
