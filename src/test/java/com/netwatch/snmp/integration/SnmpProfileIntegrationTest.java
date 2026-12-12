
package com.netwatch.snmp.integration;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
@Transactional
class SnmpProfileIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_snmp_test")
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
    private SnmpProfileRepository repository;

    private Long deviceId;

    @BeforeEach
    void setUp() {

        deviceId = createDevice(
                "SNMP Test Server",
                "127.0.0.1"
        );
    }

    @Test
    void shouldReturnEmptyForMissingProfile() {

        assertTrue(
                repository.findByDeviceId(deviceId)
                        .isEmpty()
        );
    }

    @Test
    void shouldCreateSnmpV3Profile() {

        SnmpProfile profile = repository.save(
                deviceId,
                SnmpVersion.V3,
                "LINUX",
                true
        );

        assertNotNull(profile.id());
        assertEquals(deviceId, profile.deviceId());
        assertEquals(SnmpVersion.V3, profile.version());
        assertEquals("LINUX", profile.credentialKey());
        assertTrue(profile.enabled());

        assertNotNull(profile.createdAt());
        assertNotNull(profile.updatedAt());

        SnmpProfile saved = repository
                .findByDeviceId(deviceId)
                .orElseThrow();

        assertEquals(profile, saved);
    }

    @Test
    void shouldUpdateExistingProfile() {

        SnmpProfile original = repository.save(
                deviceId,
                SnmpVersion.V2C,
                "CISCO",
                true
        );

        SnmpProfile updated = repository.save(
                deviceId,
                SnmpVersion.V3,
                "CISCO_SECURE",
                false
        );

        assertEquals(original.id(), updated.id());

        assertEquals(
                SnmpVersion.V3,
                updated.version()
        );

        assertEquals(
                "CISCO_SECURE",
                updated.credentialKey()
        );

        assertFalse(updated.enabled());

        assertEquals(
                original.createdAt(),
                updated.createdAt()
        );

        assertFalse(
                updated.updatedAt()
                        .isBefore(original.updatedAt())
        );

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM snmp_profiles
                WHERE device_id = ?
                """,
                Integer.class,
                deviceId
        );

        assertEquals(1, count);
    }

    @Test
    void shouldSupportDifferentDeviceProfiles() {

        Long secondDeviceId = createDevice(
                "Second SNMP Device",
                "127.0.0.2"
        );

        repository.save(
                deviceId,
                SnmpVersion.V2C,
                "CISCO",
                true
        );

        repository.save(
                secondDeviceId,
                SnmpVersion.V3,
                "JUNIPER",
                true
        );

        SnmpProfile first = repository
                .findByDeviceId(deviceId)
                .orElseThrow();

        SnmpProfile second = repository
                .findByDeviceId(secondDeviceId)
                .orElseThrow();

        assertEquals(SnmpVersion.V2C, first.version());
        assertEquals(SnmpVersion.V3, second.version());

        assertEquals("CISCO", first.credentialKey());
        assertEquals("JUNIPER", second.credentialKey());

        assertNotEquals(first.id(), second.id());
    }

    @Test
    void shouldDeleteProfile() {

        repository.save(
                deviceId,
                SnmpVersion.V3,
                "LINUX",
                true
        );

        assertTrue(
                repository.deleteByDeviceId(deviceId)
        );

        assertTrue(
                repository.findByDeviceId(deviceId)
                        .isEmpty()
        );

        assertFalse(
                repository.deleteByDeviceId(deviceId)
        );
    }

    @Test
    void shouldDeleteProfileWhenDeviceIsDeleted() {

        repository.save(
                deviceId,
                SnmpVersion.V3,
                "LINUX",
                true
        );

        jdbcTemplate.update(
                "DELETE FROM devices WHERE id = ?",
                deviceId
        );

        assertTrue(
                repository.findByDeviceId(deviceId)
                        .isEmpty()
        );
    }

    @Test
    void shouldRejectInvalidCredentialKey() {

        assertThrows(
                DataIntegrityViolationException.class,
                () -> repository.save(
                        deviceId,
                        SnmpVersion.V3,
                        "invalid key",
                        true
                )
        );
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
}
