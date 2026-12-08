
package com.netwatch.incident;

import com.netwatch.monitoring.scheduler.CheckClaimService;
import com.netwatch.monitoring.scheduler.CheckCompletionService;
import com.netwatch.monitoring.scheduler.ScheduledCheck;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.incident.service.IncidentService;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
class IncidentIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_incident_test")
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

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CheckClaimService claimService;

    @Autowired
    private CheckCompletionService completionService;

    private Long checkId;

    @BeforeEach
    void setUp() {

        jdbcTemplate.update("DELETE FROM incidents");
        jdbcTemplate.update("DELETE FROM check_results");
        jdbcTemplate.update("DELETE FROM monitoring_checks");
        jdbcTemplate.update("DELETE FROM devices");

        Long deviceId = jdbcTemplate.queryForObject(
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
                "Incident test server",
                "127.0.0.1",
                "SERVER"
        );

        checkId = jdbcTemplate.queryForObject(
                """
                INSERT INTO monitoring_checks (
                    device_id,
                    name,
                    check_type,
                    port,
                    failure_threshold,
                    enabled
                )
                VALUES (?, ?, ?, ?, 3, TRUE)
                RETURNING id
                """,
                Long.class,
                deviceId,
                "TCP Availability",
                "TCP",
                8080
        );
    }

    @Test
    void shouldOpenIncidentAfterFailureThreshold() {

        complete(ProbeResult.up(10));

        complete(ProbeResult.down("Timeout"));
        assertEquals(0, count("OPEN"));

        complete(ProbeResult.down("Timeout"));
        assertEquals(0, count("OPEN"));

        complete(ProbeResult.down("Timeout"));
        assertEquals(1, count("OPEN"));

        String severity = jdbcTemplate.queryForObject(
                """
                SELECT severity
                FROM incidents
                WHERE check_id = ?
                  AND status = 'OPEN'
                """,
                String.class,
                checkId
        );

        assertEquals("MAJOR", severity);
    }

    @Test
    void shouldPreventDuplicateIncidents() {

        failThreeTimes();

        complete(ProbeResult.down("Timeout"));
        complete(ProbeResult.down("Timeout"));

        assertEquals(1, count("OPEN"));
        assertEquals(1, totalIncidents());
    }

    @Test
    void shouldResolveIncidentAfterRecovery() {

        failThreeTimes();

        assertEquals(1, count("OPEN"));

        complete(ProbeResult.up(5));

        assertEquals(0, count("OPEN"));
        assertEquals(1, count("RESOLVED"));

        Boolean resolved = jdbcTemplate.queryForObject(
                """
                SELECT resolved_at IS NOT NULL
                   AND resolved_at >= opened_at
                FROM incidents
                WHERE check_id = ?
                """,
                Boolean.class,
                checkId
        );

        assertTrue(Boolean.TRUE.equals(resolved));
    }

    @Test
    void shouldPreserveIncidentOnUnknownResult() {

        complete(
                ProbeResult.unknown("Configuration error")
        );

        assertEquals(0, totalIncidents());

        failThreeTimes();

        complete(
                ProbeResult.unknown("Configuration error")
        );

        assertEquals(1, count("OPEN"));
        assertEquals(0, count("RESOLVED"));
    }

    @Test
    void shouldCreateNewIncidentAfterPreviousRecovery() {

        failThreeTimes();

        complete(ProbeResult.up(10));

        failThreeTimes();

        assertEquals(1, count("OPEN"));
        assertEquals(1, count("RESOLVED"));
        assertEquals(2, totalIncidents());
    }


    @Test
    void shouldSupportAllSeverityLevels() {

        for (IncidentSeverity severity :
                IncidentSeverity.values()) {

            incidentService.updateSeverity(
                    checkId,
                    severity
            );

            assertEquals(
                    severity,
                    incidentService.getSeverity(checkId)
            );

            failThreeTimes();

            String actual = jdbcTemplate.queryForObject(
                    """
                    SELECT severity
                    FROM incidents
                    WHERE check_id = ?
                      AND status = 'OPEN'
                    """,
                    String.class,
                    checkId
            );

            assertEquals(severity.name(), actual);

            complete(ProbeResult.up(10));

            assertEquals(0, count("OPEN"));
        }

        assertEquals(5, totalIncidents());
    }

    @Test
    void shouldPreserveHistoricalSeverity() {

        incidentService.updateSeverity(
                checkId,
                IncidentSeverity.MINOR
        );

        failThreeTimes();

        incidentService.updateSeverity(
                checkId,
                IncidentSeverity.CRITICAL
        );

        String originalSeverity =
                jdbcTemplate.queryForObject(
                        """
                        SELECT severity
                        FROM incidents
                        WHERE check_id = ?
                          AND status = 'OPEN'
                        """,
                        String.class,
                        checkId
                );

        assertEquals("MINOR", originalSeverity);

        complete(ProbeResult.up(10));

        failThreeTimes();

        String newSeverity =
                jdbcTemplate.queryForObject(
                        """
                        SELECT severity
                        FROM incidents
                        WHERE check_id = ?
                          AND status = 'OPEN'
                        """,
                        String.class,
                        checkId
                );

        assertEquals("CRITICAL", newSeverity);

        assertEquals(2, totalIncidents());
    }


    private void failThreeTimes() {

        for (int i = 0; i < 3; i++) {

            complete(
                    ProbeResult.down("Connection timeout")
            );
        }
    }

    private void complete(ProbeResult result) {

        jdbcTemplate.update(
                """
                UPDATE monitoring_checks
                SET next_run_at = clock_timestamp()
                    - INTERVAL '1 second'
                WHERE id = ?
                """,
                checkId
        );

        ScheduledCheck check =
                claimService.claimDueChecks(1).getFirst();

        assertEquals(checkId, check.checkId());

        assertTrue(
                completionService.complete(check, result)
        );
    }

    private int count(String status) {

        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM incidents
                WHERE check_id = ?
                  AND status = ?
                """,
                Integer.class,
                checkId,
                status
        );
    }

    private int totalIncidents() {

        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM incidents
                WHERE check_id = ?
                """,
                Integer.class,
                checkId
        );
    }
}
