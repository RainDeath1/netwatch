
package com.netwatch.trigger.integration;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.trigger.entity.MetricTrigger;
import com.netwatch.trigger.entity.MetricTrigger.Definition;
import com.netwatch.trigger.enums.TriggerOperator;
import com.netwatch.trigger.enums.TriggerState;
import com.netwatch.trigger.repository.TriggerRepository;
import com.netwatch.trigger.service.TriggerEvaluationService;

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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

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
class TriggerEvaluationIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_trigger_eval_test")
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
    private TriggerEvaluationService evaluationService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long deviceId;

    private MetricTrigger trigger;

    private static final String CPU =
            "system.cpu.utilization";

    @BeforeEach
    void setUp() {

        deviceId = createDevice(
                "Trigger Evaluation Server",
                "192.168.56.10"
        );

        trigger = createTrigger(true);
    }

    @Test
    void shouldOpenAndResolveIncident() {

        saveSample(1, 85);
        saveSample(2, 90);

        var first = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(2, first.processedSamples());
        assertEquals(0, first.openedIncidents());
        assertEquals(2, current().breachCount());
        assertEquals(TriggerState.NORMAL, current().state());

        saveSample(3, 95);

        var opened = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(1, opened.openedIncidents());
        assertEquals(TriggerState.PROBLEM, current().state());
        assertEquals(1L, countIncidents("OPEN"));

        saveSample(4, 98);
        saveSample(5, 75);

        var stillProblem = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(0, stillProblem.openedIncidents());
        assertEquals(0, stillProblem.resolvedIncidents());
        assertEquals(1L, countIncidents("OPEN"));

        saveSample(6, 65);

        evaluationService.evaluate(trigger.id());

        assertEquals(1, current().recoveryCount());
        assertEquals(TriggerState.PROBLEM, current().state());

        saveSample(7, 60);

        var resolved = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(1, resolved.resolvedIncidents());
        assertEquals(TriggerState.NORMAL, current().state());

        assertEquals(0L, countIncidents("OPEN"));
        assertEquals(1L, countIncidents("RESOLVED"));

        assertEquals(
                0,
                BigDecimal.valueOf(60)
                        .compareTo(current().lastValue())
        );
    }

    @Test
    void shouldNotProcessSameSampleTwice() {

        Long sampleId = saveSample(1, 95);

        var first = evaluationService.evaluate(
                trigger.id()
        );

        var second = evaluationService.evaluate(
                trigger.id()
        );

        var third = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(1, first.processedSamples());
        assertEquals(0, second.processedSamples());
        assertEquals(0, third.processedSamples());

        assertEquals(1, current().breachCount());

        assertEquals(
                sampleId,
                current().lastMetricId()
        );

        assertEquals(0L, countIncidents("OPEN"));
    }

    @Test
    void shouldIgnoreMetricsBeforeTriggerCreation() {

        saveSample(-120, 99);
        saveSample(-60, 99);
        saveSample(-1, 99);
        saveSample(0, 99);

        var result = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(0, result.processedSamples());
        assertEquals(0, current().breachCount());
        assertEquals(TriggerState.NORMAL, current().state());
        assertEquals(0L, countIncidents("OPEN"));

        saveSample(1, 95);

        var newResult = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(1, newResult.processedSamples());
        assertEquals(1, current().breachCount());
    }

    @Test
    void shouldSkipDisabledTrigger() {

        MetricTrigger disabled = createTrigger(false);

        saveSample(1, 95);
        saveSample(2, 95);
        saveSample(3, 95);

        var result = evaluationService.evaluate(
                disabled.id()
        );

        assertEquals(0, result.processedSamples());
        assertEquals(0, result.openedIncidents());

        MetricTrigger actual =
                repository.findById(disabled.id())
                        .orElseThrow();

        assertEquals(TriggerState.NORMAL, actual.state());
        assertNull(actual.lastMetricId());
    }

    @Test
    void shouldSkipDisabledDevice() {

        jdbcTemplate.update(
                """
                UPDATE devices
                SET enabled = FALSE
                WHERE id = ?
                """,
                deviceId
        );

        saveSample(1, 95);
        saveSample(2, 95);
        saveSample(3, 95);

        var result = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(0, result.processedSamples());
        assertEquals(0, result.openedIncidents());

        assertEquals(TriggerState.NORMAL, current().state());
        assertNull(current().lastMetricId());
    }

    @Test
    void shouldProcessOnlyTargetMetrics() {

        Long anotherDevice = createDevice(
                "Another Server",
                "192.168.56.20"
        );

        Long interfaceId = jdbcTemplate.queryForObject(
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
                deviceId
        );

        Instant time = trigger.createdAt()
                .plusSeconds(1);

        insertMetric(
                anotherDevice,
                null,
                CPU,
                time,
                99
        );

        insertMetric(
                deviceId,
                null,
                "system.memory.utilization",
                time,
                99
        );

        insertMetric(
                deviceId,
                interfaceId,
                CPU,
                time,
                99
        );

        Long expectedId = saveSample(2, 85);

        var result = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(1, result.processedSamples());
        assertEquals(1, current().breachCount());

        assertEquals(
                expectedId,
                current().lastMetricId()
        );
    }

    @Test
    void shouldProcessSamplesWithSameTimestamp() {

        saveSample(1, 85);
        saveSample(1, 90);

        Long lastId = saveSample(1, 95);

        var result = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(3, result.processedSamples());
        assertEquals(1, result.openedIncidents());

        assertEquals(
                lastId,
                current().lastMetricId()
        );

        Long nextId = saveSample(1, 96);

        var next = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(1, next.processedSamples());
        assertEquals(0, next.openedIncidents());

        assertEquals(
                nextId,
                current().lastMetricId()
        );

        assertEquals(1L, countIncidents("OPEN"));
    }

    @Test
    void shouldProcessMetricsInBatches() {

        for (int i = 1; i <= 101; i++) {

            saveSample(i, 50);
        }

        var first = evaluationService.evaluate(
                trigger.id()
        );

        var second = evaluationService.evaluate(
                trigger.id()
        );

        var third = evaluationService.evaluate(
                trigger.id()
        );

        assertEquals(100, first.processedSamples());
        assertEquals(1, second.processedSamples());
        assertEquals(0, third.processedSamples());

        assertEquals(TriggerState.NORMAL, current().state());
        assertEquals(0L, countIncidents("OPEN"));
    }

    private MetricTrigger createTrigger(boolean enabled) {

        return repository.create(
                new Definition(
                        deviceId,
                        null,
                        "CPU High",
                        "Integration evaluation test",
                        CPU,
                        TriggerOperator.GT,
                        BigDecimal.valueOf(80),
                        BigDecimal.valueOf(70),
                        IncidentSeverity.MAJOR,
                        3,
                        2,
                        enabled
                )
        );
    }

    private MetricTrigger current() {

        return repository.findById(trigger.id())
                .orElseThrow();
    }

    private Long saveSample(
            long seconds,
            int value) {

        return insertMetric(
                deviceId,
                null,
                CPU,
                trigger.createdAt().plusSeconds(seconds),
                value
        );
    }

    private Long insertMetric(
            Long device,
            Long interfaceId,
            String metricName,
            Instant collectedAt,
            int value) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO metrics (
                    device_id,
                    interface_id,
                    metric_name,
                    metric_value,
                    unit,
                    collected_at
                )
                VALUES (?, ?, ?, ?, '%', ?)
                RETURNING id
                """,
                Long.class,
                device,
                interfaceId,
                metricName,
                BigDecimal.valueOf(value),
                collectedAt.atOffset(ZoneOffset.UTC)
        );
    }

    private long countIncidents(String status) {

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM incidents
                WHERE trigger_id = ?
                  AND status = ?
                """,
                Long.class,
                trigger.id(),
                status
        );

        return count == null ? 0 : count;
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
