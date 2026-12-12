
package com.netwatch.snmp.integration;

import com.netwatch.snmp.entity.NetworkInterface;
import com.netwatch.snmp.model.DiscoveredInterface;
import com.netwatch.snmp.service.NetworkInterfaceService;

import org.junit.jupiter.api.BeforeEach;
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
class NetworkInterfaceIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_interface_test")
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

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private NetworkInterfaceService service;

    private Long deviceId;

    @BeforeEach
    void setUp() {

        deviceId = createDevice("Interface Test Server");
    }

    @Test
    void shouldSaveDiscoveredInterfaces() {

        int saved = service.saveDiscovered(
                deviceId,
                List.of(
                        networkInterface(2, "eth0", "UP"),
                        networkInterface(1, "lo", "UP")
                )
        );

        assertEquals(2, saved);

        List<NetworkInterface> result =
                service.findByDeviceId(deviceId);

        assertEquals(2, result.size());

        assertEquals("lo", result.get(0).getName());
        assertEquals("eth0", result.get(1).getName());

        NetworkInterface eth0 = result.get(1);

        assertEquals(deviceId, eth0.getDeviceId());
        assertEquals("UP", eth0.getAdminStatus());
        assertEquals("UP", eth0.getOperStatus());

        assertEquals(
                1_000_000_000L,
                eth0.getSpeedBps().longValue()
        );

        assertNotNull(eth0.getId());
        assertNotNull(eth0.getLastPolledAt());
        assertNotNull(eth0.getCreatedAt());

        assertEquals(2L, service.countByDeviceId(deviceId));
    }

    @Test
    void shouldUpdateInterfaceWithoutCreatingDuplicate() {

        service.saveDiscovered(
                deviceId,
                List.of(
                        networkInterface(2, "eth0", "UP")
                )
        );

        NetworkInterface original =
                service.findByDeviceId(deviceId).getFirst();

        service.saveDiscovered(
                deviceId,
                List.of(
                        networkInterface(2, "eth0", "DOWN")
                )
        );

        List<NetworkInterface> result =
                service.findByDeviceId(deviceId);

        assertEquals(1, result.size());

        NetworkInterface updated = result.getFirst();

        assertEquals(original.getId(), updated.getId());

        assertEquals(
                original.getCreatedAt(),
                updated.getCreatedAt()
        );

        assertEquals("UP", updated.getAdminStatus());
        assertEquals("DOWN", updated.getOperStatus());
    }

    @Test
    void shouldKeepInterfacesOfDifferentDevicesSeparate() {

        Long secondDeviceId =
                createDevice("Second Interface Test Server");

        service.saveDiscovered(
                deviceId,
                List.of(
                        networkInterface(2, "eth0", "UP")
                )
        );

        service.saveDiscovered(
                secondDeviceId,
                List.of(
                        networkInterface(2, "eth1", "DOWN")
                )
        );

        NetworkInterface first =
                service.findByDeviceId(deviceId).getFirst();

        NetworkInterface second =
                service.findByDeviceId(secondDeviceId)
                        .getFirst();

        assertNotEquals(first.getId(), second.getId());

        assertEquals("eth0", first.getName());
        assertEquals("eth1", second.getName());

        assertEquals("UP", first.getOperStatus());
        assertEquals("DOWN", second.getOperStatus());

        assertEquals(1L, service.countByDeviceId(deviceId));

        assertEquals(
                1L,
                service.countByDeviceId(secondDeviceId)
        );
    }

    private Long createDevice(String name) {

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
                "127.0.0.1"
        );
    }

    private DiscoveredInterface networkInterface(
            int index,
            String name,
            String operStatus) {

        return new DiscoveredInterface(
                index,
                name,
                "Test interface",
                null,
                1_000_000_000L,
                "UP",
                operStatus
        );
    }
}
