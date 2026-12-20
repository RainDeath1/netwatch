package com.netwatch.snmp.service;

import com.netwatch.snmp.model.DiscoveredInterface;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.trigger.entity.MetricTrigger;
import com.netwatch.trigger.entity.MetricTrigger.Definition;
import com.netwatch.trigger.enums.TriggerOperator;

import com.netwatch.trigger.repository.TriggerRepository;
import com.netwatch.trigger.service.TriggerEvaluationService;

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
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "netwatch.scheduler.enabled=false",
        "netwatch.metrics.scheduler.enabled=false",
        "netwatch.discovery.scheduler.enabled=false",
        "netwatch.system-metrics.scheduler.enabled=false",
        "netwatch.notification.scheduler.enabled=false",
        "netwatch.trigger.scheduler.enabled=false"
})
@Testcontainers
@Transactional
class InterfacePollIntegrationTest {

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

    @Autowired
    private InterfacePollService polls;

    @Test
    void savesOnlyPolledPortsAndEvaluatesNewSamplesOnce() {
        Long device = jdbcTemplate.queryForObject("""
                INSERT INTO devices(name, host, device_type, enabled)
                VALUES ('Poll test', '192.0.2.77', 'SERVER', TRUE) RETURNING id
                """, Long.class);
        assertEquals(2, polls.savePoll(device, List.of(port(1, "UP", "UP"), port(3, "UP", "UP"))));
        Long id = jdbcTemplate.queryForObject("""
                SELECT id FROM network_interfaces WHERE device_id=? AND interface_index=3
                """, Long.class, device);
        MetricTrigger rule = repository.create(new Definition(device, id, "Test link", null,
                "interface.link.down", TriggerOperator.GT, new BigDecimal("0.5"),
                BigDecimal.ZERO, IncidentSeverity.CRITICAL, 2, 2, true));
        // CURRENT_TIMESTAMP is fixed within this test transaction. Set the cursor after setup.
        jdbcTemplate.update("UPDATE metric_triggers SET created_at=clock_timestamp() WHERE id=?", rule.id());
        assertEquals(0, evaluationService.evaluate(rule.id()).processedSamples());
        assertEquals(0, polls.savePoll(device, List.of()));
        assertEquals(0, evaluationService.evaluate(rule.id()).processedSamples());
        pollTwice(device, "DOWN", "DOWN");
        var disabled = evaluationService.evaluate(rule.id());
        assertEquals(2, disabled.processedSamples());
        assertEquals(0, disabled.openedIncidents());
        pollTwice(device, "UP", "LOWER_LAYER_DOWN");
        assertEquals(1, evaluationService.evaluate(rule.id()).openedIncidents());
        assertEquals(0, evaluationService.evaluate(rule.id()).processedSamples());
        pollTwice(device, "UP", "UNKNOWN");
        assertEquals(0, evaluationService.evaluate(rule.id()).resolvedIncidents());
        pollTwice(device, "UP", "UP");
        assertEquals(1, evaluationService.evaluate(rule.id()).resolvedIncidents());
        assertEquals(3L, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM metrics WHERE device_id=? AND interface_id<>?
                """, Long.class, device, id));
        assertEquals(27L, jdbcTemplate.queryForObject("""
                SELECT count(*) FROM metrics WHERE device_id=? AND interface_id=?
                """, Long.class, device, id));
    }

    private void pollTwice(Long device, String admin, String oper) {
        for (int i = 0; i < 2; i++) {
            polls.savePoll(device, List.of(port(3, admin, oper)));
        }
    }

    private DiscoveredInterface port(int index, String admin, String oper) {
        return new DiscoveredInterface(index, "test" + index, null, null,
                1_000_000_000L, admin, oper);
    }
}
