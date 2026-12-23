
package com.netwatch.monitoring;

import com.netwatch.common.ExecutionLimits;
import com.netwatch.monitoring.scheduler.CheckClaimService;
import com.netwatch.monitoring.scheduler.CheckCompletionService;
import com.netwatch.monitoring.scheduler.MonitoringScheduler;
import com.netwatch.monitoring.scheduler.ScheduledCheck;

import com.netwatch.probe.executor.ProbeExecutor;
import com.netwatch.probe.model.ProbeResult;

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

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
class MonitoringSchedulerIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_engine_test")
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

        registry.add("netwatch.probe.allowed-hosts",
                () -> "127.0.0.1/32");
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CheckClaimService claimService;

    @Autowired
    private CheckCompletionService completionService;

    @Autowired
    private ProbeExecutor probeExecutor;

    @BeforeEach
    void setUp() {

        jdbcTemplate.update("DELETE FROM incidents");
        jdbcTemplate.update("DELETE FROM check_results");
        jdbcTemplate.update("DELETE FROM monitoring_checks");
        jdbcTemplate.update("DELETE FROM devices");
    }

    @Test
    void shouldExecuteAndSaveTcpCheck() throws Exception {

        try (ServerSocket server = new ServerSocket()) {

            server.bind(
                    new InetSocketAddress("127.0.0.1", 0)
            );

            Long checkId = createCheck(
                    server.getLocalPort()
            );

            MonitoringScheduler scheduler =
                    new MonitoringScheduler(
                            claimService,
                            completionService,
                            probeExecutor, new ExecutionLimits(16, 120, 120, 3)
                    );

            try {

                scheduler.tick();

                assertTimeout(
                        Duration.ofSeconds(15),
                        () -> {

                            long deadline =
                                    System.nanoTime()
                                            + Duration.ofSeconds(10)
                                            .toNanos();

                            while (resultCount(checkId) == 0
                                    && System.nanoTime() < deadline) {

                                Thread.sleep(100);
                            }

                            assertEquals(
                                    1,
                                    resultCount(checkId)
                            );
                        }
                );

                assertEquals("UP", status(checkId));

                assertEquals(0, failures(checkId));

                assertTrue(
                        claimService.claimDueChecks(10)
                                .isEmpty()
                );

            } finally {

                scheduler.shutdown();
            }
        }
    }

    @Test
    void shouldApplyFailureThresholdAndRecover() {

        Long checkId = createCheck(22);

        complete(checkId, ProbeResult.up(10));

        assertEquals("UP", status(checkId));

        complete(checkId, ProbeResult.down("Timeout"));

        assertEquals("UP", status(checkId));
        assertEquals(1, failures(checkId));

        complete(checkId, ProbeResult.down("Timeout"));

        assertEquals("UP", status(checkId));
        assertEquals(2, failures(checkId));

        complete(checkId, ProbeResult.down("Timeout"));

        assertEquals("DOWN", status(checkId));
        assertEquals(3, failures(checkId));

        complete(checkId, ProbeResult.up(5));

        assertEquals("UP", status(checkId));
        assertEquals(0, failures(checkId));
        assertEquals(5, resultCount(checkId));
    }

    @Test
    void shouldHandleUnknownResult() {

        Long checkId = createCheck(22);

        complete(checkId, ProbeResult.down("Timeout"));

        assertEquals(1, failures(checkId));

        complete(
                checkId,
                ProbeResult.unknown("Configuration error")
        );

        assertEquals("UNKNOWN", status(checkId));
        assertEquals(0, failures(checkId));
        assertEquals(2, resultCount(checkId));
    }

    @Test
    void shouldRejectExpiredWorkerResult() {

        Long checkId = createCheck(22);

        ScheduledCheck oldCheck =
                claimService.claimDueChecks(1).getFirst();

        jdbcTemplate.update(
                """
                UPDATE monitoring_checks
                SET lease_until = clock_timestamp()
                    - INTERVAL '1 second'
                WHERE id = ?
                """,
                checkId
        );

        ScheduledCheck newCheck =
                claimService.claimDueChecks(1).getFirst();

        assertFalse(
                completionService.complete(
                        oldCheck,
                        ProbeResult.down("Old result")
                )
        );

        assertTrue(
                completionService.complete(
                        newCheck,
                        ProbeResult.up(10)
                )
        );

        assertEquals(1, resultCount(checkId));
        assertEquals("UP", status(checkId));
    }

    @Test
    void shouldRejectChangedCheckConfiguration() {

        Long checkId = createCheck(22);

        ScheduledCheck check =
                claimService.claimDueChecks(1).getFirst();

        jdbcTemplate.update(
                """
                UPDATE monitoring_checks
                SET port = 443
                WHERE id = ?
                """,
                checkId
        );

        assertFalse(
                completionService.complete(
                        check,
                        ProbeResult.up(10)
                )
        );

        assertEquals(0, resultCount(checkId));

        ScheduledCheck updatedCheck =
                claimService.claimDueChecks(1).getFirst();

        assertEquals(
                Integer.valueOf(443),
                updatedCheck.port()
        );
    }

    private void complete(
            Long checkId,
            ProbeResult result) {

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

        assertTrue(
                completionService.complete(check, result)
        );
    }

    private String status(Long checkId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM monitoring_checks
                WHERE id = ?
                """,
                String.class,
                checkId
        );
    }

    private int failures(Long checkId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT consecutive_failures
                FROM monitoring_checks
                WHERE id = ?
                """,
                Integer.class,
                checkId
        );
    }

    private int resultCount(Long checkId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM check_results
                WHERE check_id = ?
                """,
                Integer.class,
                checkId
        );
    }

    private Long createCheck(int port) {

        Long deviceId = jdbcTemplate.queryForObject(
                """
                INSERT INTO devices (
                    name,
                    host,
                    device_type,
                    enabled
                )
                VALUES (?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                "Local test server",
                "127.0.0.1",
                "SERVER",
                true
        );

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO monitoring_checks (
                    device_id,
                    name,
                    check_type,
                    port,
                    enabled
                )
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                deviceId,
                "TCP test",
                "TCP",
                port,
                true
        );
    }
}
