
package com.netwatch.trigger.integration;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.trigger.entity.MetricTrigger;
import com.netwatch.trigger.entity.MetricTrigger.Definition;
import com.netwatch.trigger.enums.TriggerOperator;
import com.netwatch.trigger.enums.TriggerState;
import com.netwatch.trigger.repository.TriggerRepository;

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

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "netwatch.scheduler.enabled=false",
        "netwatch.metrics.scheduler.enabled=false",
        "netwatch.discovery.scheduler.enabled=false",
        "netwatch.system-metrics.scheduler.enabled=false",
        "netwatch.trigger.scheduler.enabled=false"
})
@Testcontainers
@Transactional
class TriggerRepositoryIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_trigger_test")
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

    @Autowired
    private TriggerRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long deviceId;

    @BeforeEach
    void setUp() {

        deviceId = createDevice(
                "Trigger Test Server",
                "192.168.56.10",
                true
        );
    }

    @Test
    void shouldCreateSystemMetricTrigger() {

        MetricTrigger trigger = repository.create(
                definition(
                        deviceId,
                        null,
                        "CPU High",
                        true
                )
        );

        assertNotNull(trigger.id());
        assertEquals(deviceId, trigger.deviceId());
        assertNull(trigger.interfaceId());

        assertEquals(
                "system.cpu.utilization",
                trigger.metricName()
        );

        assertEquals(
                TriggerOperator.GT,
                trigger.comparisonOperator()
        );

        assertEquals(
                IncidentSeverity.MAJOR,
                trigger.severity()
        );

        assertEquals(TriggerState.NORMAL, trigger.state());
        assertEquals(0, trigger.breachCount());
        assertEquals(0, trigger.recoveryCount());

        assertNull(trigger.lastMetricId());
        assertNull(trigger.lastValue());
        assertNull(trigger.lastEvaluatedAt());

        assertNotNull(trigger.createdAt());
        assertTrue(trigger.enabled());

        assertTrue(
                repository.findById(trigger.id())
                        .isPresent()
        );
    }

    @Test
    void shouldCreateInterfaceTrigger() {

        Long interfaceId = createInterface(deviceId);

        MetricTrigger trigger = repository.create(
                definition(
                        deviceId,
                        interfaceId,
                        "Interface High",
                        true
                )
        );

        assertEquals(
                interfaceId,
                trigger.interfaceId()
        );

        assertEquals(
                "interface.in.utilization",
                trigger.metricName()
        );
    }

    @Test
    void shouldFilterAndPaginateTriggers() {

        MetricTrigger first = repository.create(
                definition(
                        deviceId,
                        null,
                        "CPU High",
                        true
                )
        );

        MetricTrigger second = repository.create(
                definition(
                        deviceId,
                        null,
                        "CPU Critical",
                        true
                )
        );

        Long anotherDevice = createDevice(
                "Another Server",
                "192.168.56.20",
                true
        );

        repository.create(
                definition(
                        anotherDevice,
                        null,
                        "Another CPU",
                        true
                )
        );

        List<MetricTrigger> triggers =
                repository.findAll(deviceId, 100, 0);

        assertEquals(2, triggers.size());

        assertEquals(
                first.id(),
                repository.findAll(deviceId, 1, 0)
                        .getFirst()
                        .id()
        );

        assertEquals(
                second.id(),
                repository.findAll(deviceId, 1, 1)
                        .getFirst()
                        .id()
        );
    }

    @Test
    void shouldSelectOnlyEnabledTriggersAndDevices() {

        MetricTrigger enabled = repository.create(
                definition(
                        deviceId,
                        null,
                        "Enabled Trigger",
                        true
                )
        );

        MetricTrigger disabled = repository.create(
                definition(
                        deviceId,
                        null,
                        "Disabled Trigger",
                        false
                )
        );

        Long disabledDevice = createDevice(
                "Disabled Server",
                "192.168.56.30",
                false
        );

        MetricTrigger unavailable = repository.create(
                definition(
                        disabledDevice,
                        null,
                        "Disabled Device Trigger",
                        true
                )
        );

        List<Long> ids = repository.findEnabledIds();

        assertTrue(ids.contains(enabled.id()));
        assertFalse(ids.contains(disabled.id()));
        assertFalse(ids.contains(unavailable.id()));
    }

    @Test
    void shouldFindTriggerForUpdate() {

        MetricTrigger trigger = repository.create(
                definition(
                        deviceId,
                        null,
                        "CPU High",
                        true
                )
        );

        MetricTrigger locked =
                repository.findByIdForUpdate(
                        trigger.id()
                ).orElseThrow();

        assertEquals(trigger.id(), locked.id());
        assertEquals(TriggerState.NORMAL, locked.state());

        assertTrue(
                repository.findByIdForUpdate(-1L)
                        .isEmpty()
        );
    }

    @Test
    void shouldRejectInterfaceFromAnotherDevice() {

        Long anotherDevice = createDevice(
                "Another Server",
                "192.168.56.40",
                true
        );

        Long interfaceId =
                createInterface(anotherDevice);

        assertThrows(
                DataIntegrityViolationException.class,
                () -> repository.create(
                        definition(
                                deviceId,
                                interfaceId,
                                "Invalid Interface Trigger",
                                true
                        )
                )
        );
    }

    @Test
    void shouldRejectInvalidRecoveryThreshold() {

        Definition invalid = new Definition(
                deviceId,
                null,
                "Invalid CPU Trigger",
                null,
                "system.cpu.utilization",
                TriggerOperator.GT,
                BigDecimal.valueOf(80),
                BigDecimal.valueOf(90),
                IncidentSeverity.MAJOR,
                3,
                2,
                true
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> repository.create(invalid)
        );
    }

    private Definition definition(
            Long device,
            Long interfaceId,
            String name,
            boolean enabled) {

        return new Definition(
                device,
                interfaceId,
                name,
                "Integration test trigger",

                interfaceId == null
                        ? "system.cpu.utilization"
                        : "interface.in.utilization",

                TriggerOperator.GT,
                BigDecimal.valueOf(80),
                BigDecimal.valueOf(70),
                IncidentSeverity.MAJOR,
                3,
                2,
                enabled
        );
    }

    private Long createDevice(
            String name,
            String host,
            boolean enabled) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO devices (
                    name,
                    host,
                    device_type,
                    enabled
                )
                VALUES (?, ?, 'SERVER', ?)
                RETURNING id
                """,
                Long.class,
                name,
                host,
                enabled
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
}
