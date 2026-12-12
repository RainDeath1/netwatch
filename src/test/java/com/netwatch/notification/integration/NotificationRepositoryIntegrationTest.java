
package com.netwatch.notification.integration;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;
import com.netwatch.notification.repository.NotificationRepository;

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

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "netwatch.scheduler.enabled=false",
        "netwatch.metrics.scheduler.enabled=false",
        "netwatch.discovery.scheduler.enabled=false",
        "netwatch.system-metrics.scheduler.enabled=false",
        "netwatch.trigger.scheduler.enabled=false",
        "netwatch.notification.scheduler.enabled=false"
})
@Testcontainers
@Transactional
class NotificationRepositoryIntegrationTest {

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_notification_test")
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
    private NotificationRepository repository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long deviceId;

    private Long triggerId;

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
                VALUES (
                    'Notification Test Server',
                    '192.168.56.10',
                    'SERVER',
                    TRUE
                )
                RETURNING id
                """,
                Long.class
        );

        triggerId = jdbcTemplate.queryForObject(
                """
                INSERT INTO metric_triggers (
                    device_id,
                    name,
                    metric_name,
                    comparison_operator,
                    threshold_value,
                    recovery_value,
                    severity
                )
                VALUES (
                    ?,
                    'CPU High',
                    'system.cpu.utilization',
                    'GT',
                    80,
                    70,
                    'MAJOR'
                )
                RETURNING id
                """,
                Long.class,
                deviceId
        );
    }

    @Test
    void shouldEnqueueOnlyEligibleSettings() {

        Long eligible = createSetting(
                "EMAIL",
                "AVERAGE",
                true,
                true
        );

        createSetting(
                "TELEGRAM",
                "CRITICAL",
                true,
                true
        );

        createSetting(
                "EMAIL",
                "WARNING",
                false,
                true
        );

        Long incidentId = openIncident();

        assertEquals(
                1L,
                countNotifications(
                        incidentId,
                        "PROBLEM"
                )
        );

        NotificationJob job = claim();

        assertEquals(incidentId, job.incidentId());
        assertEquals(eligible, job.settingId());

        assertEquals(
                NotificationChannel.EMAIL,
                job.channel()
        );

        assertEquals(
                NotificationEventType.PROBLEM,
                job.eventType()
        );

        assertTrue(
                job.message().contains("MAJOR")
        );

        assertTrue(
                job.message().contains(
                        "Notification Test Server"
                )
        );
    }

    @Test
    void shouldEnqueueNotificationForCheckIncident() {

        createSetting(
                "EMAIL",
                "MAJOR",
                true,
                true
        );

        Long checkId = jdbcTemplate.queryForObject(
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
                    'SSH Check',
                    'TCP',
                    22,
                    60,
                    3000,
                    3,
                    TRUE,
                    'DOWN'
                )
                RETURNING id
                """,
                Long.class,
                deviceId
        );

        Long incidentId = jdbcTemplate.queryForObject(
                """
                INSERT INTO incidents (
                    check_id,
                    title,
                    description,
                    severity,
                    status
                )
                VALUES (
                    ?,
                    'SSH unavailable',
                    'Connection refused',
                    'MAJOR',
                    'OPEN'
                )
                RETURNING id
                """,
                Long.class,
                checkId
        );

        NotificationJob job = claim();

        assertEquals(
                incidentId,
                job.incidentId()
        );

        assertTrue(
                job.message().contains(
                        "SSH unavailable"
                )
        );
    }

    @Test
    void shouldEnqueueRecoveryOnlyForEligibleSettings() {

        Long eligible = createSetting(
                "EMAIL",
                "MAJOR",
                true,
                true
        );

        createSetting(
                "TELEGRAM",
                "MAJOR",
                true,
                false
        );

        Long disabled = createSetting(
                "EMAIL",
                "MAJOR",
                true,
                true
        );

        Long incidentId = openIncident();

        jdbcTemplate.update(
                """
                UPDATE notification_settings
                SET enabled = FALSE
                WHERE id = ?
                """,
                disabled
        );

        createSetting(
                "EMAIL",
                "MAJOR",
                true,
                true
        );

        resolveIncident(incidentId);

        assertEquals(
                3L,
                countNotifications(
                        incidentId,
                        "PROBLEM"
                )
        );

        assertEquals(
                1L,
                countNotifications(
                        incidentId,
                        "RECOVERY"
                )
        );

        Long recoverySetting = jdbcTemplate.queryForObject(
                """
                SELECT setting_id
                FROM notification_history
                WHERE incident_id = ?
                  AND event_type = 'RECOVERY'
                """,
                Long.class,
                incidentId
        );

        assertEquals(eligible, recoverySetting);
    }

    @Test
    void shouldNotDuplicateNotifications() {

        createSetting(
                "EMAIL",
                "MAJOR",
                true,
                true
        );

        Long incidentId = openIncident();

        jdbcTemplate.update(
                """
                UPDATE incidents
                SET status = 'OPEN'
                WHERE id = ?
                """,
                incidentId
        );

        resolveIncident(incidentId);
        resolveIncident(incidentId);

        assertEquals(
                1L,
                countNotifications(
                        incidentId,
                        "PROBLEM"
                )
        );

        assertEquals(
                1L,
                countNotifications(
                        incidentId,
                        "RECOVERY"
                )
        );
    }

    @Test
    void shouldClaimAndMarkNotificationSent() {

        createDefaultSetting();

        Long incidentId = openIncident();

        NotificationJob job = claim();

        assertEquals(
                incidentId,
                job.incidentId()
        );

        assertEquals(
                NotificationStatus.PROCESSING,
                job.status()
        );

        assertEquals(1, job.attemptCount());
        assertNotNull(job.claimToken());
        assertNotNull(job.lockedUntil());

        assertTrue(
                repository.claimNext().isEmpty()
        );

        assertTrue(
                repository.markSent(
                        job.id(),
                        job.claimToken()
                )
        );

        NotificationJob sent = current(job.id());

        assertEquals(
                NotificationStatus.SENT,
                sent.status()
        );

        assertNotNull(sent.sentAt());
        assertNull(sent.claimToken());
        assertNull(sent.lockedUntil());
        assertNull(sent.errorMessage());

        assertTrue(
                repository.claimNext().isEmpty()
        );
    }

    @Test
    void shouldRetryAndFailAfterThreeAttempts() {

        createDefaultSetting();
        openIncident();

        NotificationJob first = claim();

        assertEquals(1, first.attemptCount());

        assertTrue(
                repository.markDeliveryFailed(
                        first.id(),
                        first.claimToken(),
                        "SMTP connection failed"
                )
        );

        NotificationJob pending = current(first.id());

        assertEquals(
                NotificationStatus.PENDING,
                pending.status()
        );

        assertEquals(
                "SMTP connection failed",
                pending.errorMessage()
        );

        assertTrue(
                pending.nextAttemptAt().isAfter(
                        pending.lastAttemptAt()
                )
        );

        assertTrue(
                repository.claimNext().isEmpty()
        );

        makeRetryDue(first.id());

        NotificationJob second = claim();

        assertEquals(first.id(), second.id());
        assertEquals(2, second.attemptCount());

        assertNotEquals(
                first.claimToken(),
                second.claimToken()
        );

        assertTrue(
                repository.markDeliveryFailed(
                        second.id(),
                        second.claimToken(),
                        "SMTP unavailable"
                )
        );

        makeRetryDue(second.id());

        NotificationJob third = claim();

        assertEquals(3, third.attemptCount());

        assertTrue(
                repository.markDeliveryFailed(
                        third.id(),
                        third.claimToken(),
                        "Final delivery failure"
                )
        );

        NotificationJob failed = current(third.id());

        assertEquals(
                NotificationStatus.FAILED,
                failed.status()
        );

        assertEquals(3, failed.attemptCount());
        assertNull(failed.claimToken());
        assertNull(failed.lockedUntil());
        assertNull(failed.sentAt());

        assertTrue(
                repository.claimNext().isEmpty()
        );
    }

    @Test
    void shouldRecoverExpiredLease() {

        createDefaultSetting();
        openIncident();

        NotificationJob first = claim();

        expireLease(first.id());

        NotificationJob recovered = claim();

        assertEquals(
                first.id(),
                recovered.id()
        );

        assertEquals(
                2,
                recovered.attemptCount()
        );

        assertNotEquals(
                first.claimToken(),
                recovered.claimToken()
        );

        assertFalse(
                repository.markSent(
                        first.id(),
                        first.claimToken()
                )
        );

        assertFalse(
                repository.markDeliveryFailed(
                        first.id(),
                        first.claimToken(),
                        "Outdated worker"
                )
        );

        assertTrue(
                repository.markSent(
                        recovered.id(),
                        recovered.claimToken()
                )
        );

        assertEquals(
                NotificationStatus.SENT,
                current(recovered.id()).status()
        );
    }

    @Test
    void shouldFailExpiredFinalAttempt() {

        createDefaultSetting();
        openIncident();

        NotificationJob first = claim();

        expireLease(first.id());

        NotificationJob second = claim();

        expireLease(second.id());

        NotificationJob third = claim();

        assertEquals(3, third.attemptCount());

        expireLease(third.id());

        assertTrue(
                repository.claimNext().isEmpty()
        );

        NotificationJob failed = current(third.id());

        assertEquals(
                NotificationStatus.FAILED,
                failed.status()
        );

        assertNull(failed.claimToken());
        assertNull(failed.lockedUntil());

        assertEquals(
                "Delivery lease expired after final attempt",
                failed.errorMessage()
        );
    }

    @Test
    void shouldWaitForProblemBeforeRecovery() {

        createDefaultSetting();

        Long incidentId = openIncident();

        resolveIncident(incidentId);

        NotificationJob problem = claim();

        assertEquals(
                NotificationEventType.PROBLEM,
                problem.eventType()
        );

        assertTrue(
                repository.markDeliveryFailed(
                        problem.id(),
                        problem.claimToken(),
                        "Temporary failure"
                )
        );

        assertTrue(
                repository.claimNext().isEmpty()
        );

        makeRetryDue(problem.id());

        NotificationJob retry = claim();

        assertEquals(problem.id(), retry.id());

        assertTrue(
                repository.markSent(
                        retry.id(),
                        retry.claimToken()
                )
        );

        NotificationJob recovery = claim();

        assertEquals(
                NotificationEventType.RECOVERY,
                recovery.eventType()
        );

        assertEquals(
                incidentId,
                recovery.incidentId()
        );

        assertTrue(
                repository.markSent(
                        recovery.id(),
                        recovery.claimToken()
                )
        );

        assertTrue(
                repository.claimNext().isEmpty()
        );
    }

    @Test
    void shouldAllowRecoveryAfterProblemFails() {

        createDefaultSetting();

        Long incidentId = openIncident();

        resolveIncident(incidentId);

        NotificationJob problem = claim();

        expireLease(problem.id());

        problem = claim();

        expireLease(problem.id());

        problem = claim();

        assertEquals(3, problem.attemptCount());

        assertTrue(
                repository.markDeliveryFailed(
                        problem.id(),
                        problem.claimToken(),
                        "Delivery failed"
                )
        );

        NotificationJob recovery = claim();

        assertEquals(
                NotificationEventType.RECOVERY,
                recovery.eventType()
        );

        assertEquals(
                incidentId,
                recovery.incidentId()
        );
    }

    private Long createDefaultSetting() {

        return createSetting(
                "EMAIL",
                "MAJOR",
                true,
                true
        );
    }

    private Long createSetting(
            String channel,
            String minSeverity,
            boolean enabled,
            boolean notifyOnRecovery) {

        String recipient = channel.equals("EMAIL")
                ? "engineer@example.test"
                : "123456789";

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO notification_settings (
                    name,
                    channel,
                    recipient,
                    min_severity,
                    enabled,
                    notify_on_recovery
                )
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,

                channel + " Test Setting",

                channel,

                recipient,

                minSeverity,

                enabled,

                notifyOnRecovery
        );
    }

    private Long openIncident() {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO incidents (
                    trigger_id,
                    title,
                    description,
                    severity,
                    status,
                    opened_at
                )
                VALUES (
                    ?,
                    'CPU High',
                    'CPU utilization is 95%',
                    'MAJOR',
                    'OPEN',
                    clock_timestamp()
                )
                RETURNING id
                """,
                Long.class,
                triggerId
        );
    }

    private void resolveIncident(Long incidentId) {

        jdbcTemplate.update(
                """
                UPDATE incidents
                SET status = 'RESOLVED',
                    resolved_at = GREATEST(
                        clock_timestamp(),
                        opened_at
                    )
                WHERE id = ?
                """,
                incidentId
        );
    }

    private long countNotifications(
            Long incidentId,
            String eventType) {

        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM notification_history
                WHERE incident_id = ?
                  AND event_type = ?
                """,
                Long.class,
                incidentId,
                eventType
        );

        return count == null ? 0 : count;
    }

    private NotificationJob claim() {

        return repository.claimNext()
                .orElseThrow();
    }

    private NotificationJob current(Long id) {

        return repository.findById(id)
                .orElseThrow();
    }

    private void makeRetryDue(Long id) {

        jdbcTemplate.update(
                """
                UPDATE notification_history
                SET next_attempt_at =
                    clock_timestamp() - INTERVAL '1 second'
                WHERE id = ?
                """,
                id
        );
    }

    private void expireLease(Long id) {

        jdbcTemplate.update(
                """
                UPDATE notification_history
                SET locked_until =
                    clock_timestamp() - INTERVAL '1 second'
                WHERE id = ?
                """,
                id
        );
    }
}
