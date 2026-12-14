
package com.netwatch.sla.integration;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.sla.engine.SlaCalculator;
import com.netwatch.sla.engine.SlaCoverageCalculator;
import com.netwatch.sla.model.CheckObservation;
import com.netwatch.sla.model.OutageInterval;
import com.netwatch.sla.model.SlaCalculation;
import com.netwatch.sla.model.SlaCoverage;
import com.netwatch.sla.repository.SlaRepository;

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
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.metrics.scheduler.enabled=false",
                "netwatch.discovery.scheduler.enabled=false",
                "netwatch.system-metrics.scheduler.enabled=false",
                "netwatch.trigger.scheduler.enabled=false",
                "netwatch.notification.scheduler.enabled=false"
        }
)
@Testcontainers
@Transactional
class SlaRepositoryIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_sla_test")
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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SlaRepository repository;

    @Autowired
    private SlaCalculator calculator;

    @Autowired
    private SlaCoverageCalculator coverageCalculator;

    private final Instant start =
            Instant.parse("2026-12-01T00:00:00Z");

    private final Instant end =
            start.plusSeconds(3600);

    private Long deviceId;

    private Long checkId;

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
                "SLA Test " + UUID.randomUUID(),
                "192.168.56.10"
        );

        checkId = createCheck(22);
    }

    // ========================================
    // OUTAGE HISTORY TESTS
    // ========================================

    @Test
    void shouldReturnEmptyWhenNoOutagesExist() {

        List<OutageInterval> outages =
                repository.findByCheckId(
                        checkId,
                        start,
                        end
                );

        assertTrue(outages.isEmpty());
    }

    @Test
    void shouldFindOutageInsidePeriod() {

        createIncident(
                checkId,
                start.plusSeconds(600),
                start.plusSeconds(1200)
        );

        List<OutageInterval> outages =
                repository.findByCheckId(
                        checkId,
                        start,
                        end
                );

        assertEquals(1, outages.size());

        assertEquals(
                start.plusSeconds(600),
                outages.getFirst().openedAt()
        );

        assertEquals(
                start.plusSeconds(1200),
                outages.getFirst().resolvedAt()
        );
    }

    @Test
    void shouldFindOutagesCrossingPeriodBoundaries() {

        createIncident(
                checkId,
                start.minusSeconds(600),
                start.plusSeconds(300)
        );

        createIncident(
                checkId,
                end.minusSeconds(300),
                end.plusSeconds(600)
        );

        List<OutageInterval> outages =
                repository.findByCheckId(
                        checkId,
                        start,
                        end
                );

        assertEquals(2, outages.size());

        assertEquals(
                start.minusSeconds(600),
                outages.getFirst().openedAt()
        );

        assertEquals(
                end.plusSeconds(600),
                outages.getLast().resolvedAt()
        );
    }

    @Test
    void shouldFindOpenOutage() {

        createIncident(
                checkId,
                start.plusSeconds(1800),
                null
        );

        List<OutageInterval> outages =
                repository.findByCheckId(
                        checkId,
                        start,
                        end
                );

        assertEquals(1, outages.size());

        assertTrue(outages.getFirst().isOpen());

        assertNull(outages.getFirst().resolvedAt());
    }

    @Test
    void shouldIgnoreOutsidePeriodAndOtherChecks() {

        createIncident(
                checkId,
                start.minusSeconds(1200),
                start.minusSeconds(600)
        );

        createIncident(
                checkId,
                start.minusSeconds(600),
                start
        );

        createIncident(
                checkId,
                end,
                end.plusSeconds(600)
        );

        Long anotherCheckId = createCheck(443);

        createIncident(
                anotherCheckId,
                start.plusSeconds(100),
                start.plusSeconds(200)
        );

        List<OutageInterval> outages =
                repository.findByCheckId(
                        checkId,
                        start,
                        end
                );

        assertTrue(outages.isEmpty());
    }

    @Test
    void shouldCalculateAvailabilityFromDatabase() {

        createIncident(
                checkId,
                start.plusSeconds(1200),
                start.plusSeconds(2400)
        );

        createIncident(
                checkId,
                start.plusSeconds(600),
                start.plusSeconds(1800)
        );

        List<OutageInterval> outages =
                repository.findByCheckId(
                        checkId,
                        start,
                        end
                );

        assertEquals(2, outages.size());

        assertEquals(
                start.plusSeconds(600),
                outages.getFirst().openedAt()
        );

        SlaCalculation result =
                calculator.calculate(
                        start,
                        end,
                        outages
                );

        assertEquals(
                Duration.ofMinutes(30),
                result.downtime()
        );

        assertEquals(
                Duration.ofMinutes(30),
                result.uptime()
        );

        assertEquals(
                new BigDecimal("50.0000"),
                result.availabilityPercent()
        );

        assertEquals(1, result.outageCount());
    }

    // ========================================
    // CHECK OBSERVATION TESTS
    // ========================================

    @Test
    void shouldReturnEmptyWhenNoObservationsExist() {

        List<CheckObservation> observations =
                repository.findObservations(
                        checkId,
                        start,
                        end
                );

        assertTrue(observations.isEmpty());
    }

    @Test
    void shouldFindLatestObservationBeforePeriod() {

        createObservation(
                checkId,
                start.minusSeconds(300),
                CheckStatus.DOWN
        );

        Long latestId = createObservation(
                checkId,
                start.minusSeconds(60),
                CheckStatus.UP
        );

        List<CheckObservation> observations =
                repository.findObservations(
                        checkId,
                        start,
                        end
                );

        assertEquals(1, observations.size());

        assertEquals(
                latestId.longValue(),
                observations.getFirst().id()
        );

        assertEquals(
                CheckStatus.UP,
                observations.getFirst().status()
        );
    }

    @Test
    void shouldFindObservationsInsidePeriod() {

        createObservation(
                checkId,
                end,
                CheckStatus.DOWN
        );

        createObservation(
                checkId,
                start.plusSeconds(120),
                CheckStatus.UNKNOWN
        );

        createObservation(
                checkId,
                start,
                CheckStatus.UP
        );

        createObservation(
                checkId,
                start.plusSeconds(60),
                CheckStatus.DOWN
        );

        List<CheckObservation> observations =
                repository.findObservations(
                        checkId,
                        start,
                        end
                );

        assertEquals(3, observations.size());

        assertEquals(
                CheckStatus.UP,
                observations.get(0).status()
        );

        assertEquals(
                CheckStatus.DOWN,
                observations.get(1).status()
        );

        assertEquals(
                CheckStatus.UNKNOWN,
                observations.get(2).status()
        );
    }

    @Test
    void shouldIgnoreObservationsFromOtherChecks() {

        Long anotherCheckId = createCheck(443);

        createObservation(
                anotherCheckId,
                start.minusSeconds(30),
                CheckStatus.UP
        );

        createObservation(
                anotherCheckId,
                start.plusSeconds(60),
                CheckStatus.DOWN
        );

        List<CheckObservation> observations =
                repository.findObservations(
                        checkId,
                        start,
                        end
                );

        assertTrue(observations.isEmpty());
    }

    @Test
    void shouldCalculateCoverageFromDatabase() {

        createObservation(
                checkId,
                start.minusSeconds(60),
                CheckStatus.UP
        );

        createObservation(
                checkId,
                start.plusSeconds(60),
                CheckStatus.DOWN
        );

        createObservation(
                checkId,
                start.plusSeconds(180),
                CheckStatus.UNKNOWN
        );

        createObservation(
                checkId,
                start.plusSeconds(300),
                CheckStatus.UP
        );

        Instant reportEnd =
                start.plusSeconds(600);

        List<CheckObservation> observations =
                repository.findObservations(
                        checkId,
                        start,
                        reportEnd
                );

        SlaCoverage result =
                coverageCalculator.calculate(
                        start,
                        reportEnd,
                        Duration.ofSeconds(120),
                        observations
                );

        assertEquals(
                Duration.ofSeconds(180),
                result.uptime()
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.downtime()
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.unknownDuration()
        );

        assertEquals(
                Duration.ofSeconds(180),
                result.noDataDuration()
        );

        assertEquals(
                new BigDecimal("60.0000"),
                result.availabilityPercent()
        );

        assertEquals(
                new BigDecimal("50.0000"),
                result.coveragePercent()
        );
    }

    // ========================================
    // TEST HELPERS
    // ========================================

    private Long createCheck(int port) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO monitoring_checks (
                    device_id,
                    name,
                    check_type,
                    port,
                    interval_seconds,
                    timeout_ms,
                    failure_threshold,
                    enabled,
                    status
                )
                VALUES (
                    ?,
                    ?,
                    'TCP',
                    ?,
                    60,
                    3000,
                    3,
                    TRUE,
                    'DOWN'
                )
                RETURNING id
                """,
                Long.class,
                deviceId,
                "TCP " + port,
                port
        );
    }

    private void createIncident(
            Long targetCheckId,
            Instant openedAt,
            Instant resolvedAt) {

        jdbcTemplate.update(
                """
                INSERT INTO incidents (
                    check_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at,
                    resolved_at
                )
                VALUES (
                    ?,
                    'SLA Test Incident',
                    'Laboratory outage',
                    'MAJOR',
                    ?,
                    ?,
                    ?
                )
                """,

                targetCheckId,

                resolvedAt == null
                        ? "OPEN"
                        : "RESOLVED",

                OffsetDateTime.ofInstant(
                        openedAt,
                        ZoneOffset.UTC
                ),

                resolvedAt == null
                        ? null
                        : OffsetDateTime.ofInstant(
                        resolvedAt,
                        ZoneOffset.UTC
                )
        );
    }

    private Long createObservation(
            Long targetCheckId,
            Instant checkedAt,
            CheckStatus status) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO check_results (
                    check_id,
                    status,
                    response_time_ms,
                    error_message,
                    checked_at
                )
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """,

                Long.class,

                targetCheckId,

                status.name(),

                status == CheckStatus.UP
                        ? 10
                        : null,

                status == CheckStatus.UP
                        ? null
                        : "Laboratory check failure",

                OffsetDateTime.ofInstant(
                        checkedAt,
                        ZoneOffset.UTC
                )
        );
    }
}
