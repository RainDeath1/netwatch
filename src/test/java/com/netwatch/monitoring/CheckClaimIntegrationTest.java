
package com.netwatch.monitoring;

import com.netwatch.monitoring.scheduler.CheckClaimService;
import com.netwatch.monitoring.scheduler.ScheduledCheck;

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

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
class CheckClaimIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_scheduler_test")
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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CheckClaimService claimService;

    @BeforeEach
    void setUp() {

        jdbcTemplate.update("DELETE FROM check_results");
        jdbcTemplate.update("DELETE FROM monitoring_checks");
        jdbcTemplate.update("DELETE FROM devices");
    }

    @Test
    void shouldClaimDueCheck() {

        Long checkId = createCheck(true, true);

        List<ScheduledCheck> checks =
                claimService.claimDueChecks(10);

        assertEquals(1, checks.size());
        assertEquals(checkId, checks.getFirst().checkId());
        assertNotNull(checks.getFirst().leaseToken());

        assertTrue(
                claimService.claimDueChecks(10).isEmpty()
        );
    }

    @Test
    void shouldIgnoreDisabledChecksAndDevices() {

        createCheck(false, true);
        createCheck(true, false);

        assertTrue(
                claimService.claimDueChecks(10).isEmpty()
        );
    }

    @Test
    void shouldIgnoreFutureChecks() {

        Long checkId = createCheck(true, true);

        jdbcTemplate.update(
                """
                UPDATE monitoring_checks
                SET next_run_at = CURRENT_TIMESTAMP
                    + INTERVAL '1 hour'
                WHERE id = ?
                """,
                checkId
        );

        assertTrue(
                claimService.claimDueChecks(10).isEmpty()
        );
    }

    @Test
    void shouldReclaimExpiredLease() {

        Long checkId = createCheck(true, true);

        ScheduledCheck first =
                claimService.claimDueChecks(10).getFirst();

        jdbcTemplate.update(
                """
                UPDATE monitoring_checks
                SET lease_until = CURRENT_TIMESTAMP
                    - INTERVAL '1 second'
                WHERE id = ?
                """,
                checkId
        );

        ScheduledCheck second =
                claimService.claimDueChecks(10).getFirst();

        assertEquals(first.checkId(), second.checkId());

        assertNotEquals(
                first.leaseToken(),
                second.leaseToken()
        );
    }

    @Test
    void shouldPreventConcurrentClaims() throws Exception {

        createCheck(true, true);

        try (var executor =
                     Executors.newVirtualThreadPerTaskExecutor()) {

            var first = executor.submit(
                    () -> claimService.claimDueChecks(10)
            );

            var second = executor.submit(
                    () -> claimService.claimDueChecks(10)
            );

            int total =
                    first.get(10, TimeUnit.SECONDS).size()
                            + second.get(10, TimeUnit.SECONDS).size();

            assertEquals(1, total);
        }
    }

    private Long createCheck(
            boolean checkEnabled,
            boolean deviceEnabled) {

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
                "Scheduler test server",
                "127.0.0.1",
                "SERVER",
                deviceEnabled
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
                8080,
                checkEnabled
        );
    }
}
