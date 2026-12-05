
package com.netwatch.device;

import com.netwatch.common.exception.DeviceInUseException;
import com.netwatch.device.dto.DeviceRequest;
import com.netwatch.device.dto.DeviceResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
@Transactional
class DeviceIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private DeviceService deviceService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldApplyFlywayMigrations() {

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM flyway_schema_history
                WHERE success = true
                AND version IN (
                    '1', '2', '3', '4', '5', '6', '7',
                    '8', '9', '10', '11', '12', '13'
                )
                """,
                Integer.class
        );

        assertEquals(13, count);
    }

    @Test
    void shouldSaveDeviceToDatabase() {

        DeviceResponse response = createDevice(
                "Debian-01",
                DeviceType.SERVER,
                true
        );

        assertNotNull(response.id());
        assertNotNull(response.createdAt());
        assertNotNull(response.updatedAt());

        String savedName = jdbcTemplate.queryForObject(
                "SELECT name FROM devices WHERE id = ?",
                String.class,
                response.id()
        );

        assertEquals("Debian-01", savedName);
    }

    @Test
    void shouldFilterDevices() {

        createDevice("Debian-01", DeviceType.SERVER, true);
        createDevice("Debian-02", DeviceType.SERVER, false);
        createDevice("Router-01", DeviceType.ROUTER, true);

        List<DeviceResponse> result = deviceService.findAll(
                "debian",
                DeviceType.SERVER,
                true
        );

        assertEquals(1, result.size());
        assertEquals("Debian-01", result.getFirst().name());
        assertTrue(result.getFirst().enabled());
    }

    @Test
    void shouldPreventDeletingDeviceWithChecks() {

        DeviceResponse device = createDevice(
                "Test-Server",
                DeviceType.SERVER,
                true
        );

        jdbcTemplate.update(
                """
                INSERT INTO monitoring_checks
                    (device_id, name, check_type)
                VALUES (?, ?, ?)
                """,
                device.id(),
                "Ping check",
                "ICMP"
        );

        assertThrows(
                DeviceInUseException.class,
                () -> deviceService.delete(device.id())
        );
    }

    private DeviceResponse createDevice(
            String name,
            DeviceType type,
            boolean enabled) {

        DeviceRequest request = new DeviceRequest(
                name,
                "192.168.56.10",
                type,
                "Integration test",
                "Test Laboratory",
                enabled
        );

        return deviceService.create(request);
    }
}
