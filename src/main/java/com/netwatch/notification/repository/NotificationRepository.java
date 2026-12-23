
package com.netwatch.notification.repository;

import com.netwatch.common.ExecutionLimits;
import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;

import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.time.OffsetDateTime;

import java.util.Optional;
import java.util.UUID;

@Repository
public class NotificationRepository {

    private final ExecutionLimits limits;
    private final JdbcTemplate jdbcTemplate;

    private static final RowMapper<NotificationJob> ROW_MAPPER =
            (rs, rowNum) -> new NotificationJob(

                    rs.getLong("id"),

                    rs.getLong("incident_id"),

                    rs.getObject(
                            "setting_id",
                            Long.class
                    ),

                    NotificationChannel.valueOf(
                            rs.getString("channel")
                    ),

                    rs.getString("recipient"),

                    NotificationEventType.valueOf(
                            rs.getString("event_type")
                    ),

                    rs.getString("message"),

                    NotificationStatus.valueOf(
                            rs.getString("status")
                    ),

                    rs.getString("error_message"),

                    rs.getInt("attempt_count"),

                    readInstant(rs, "next_attempt_at"),

                    readInstant(rs, "last_attempt_at"),

                    readInstant(rs, "locked_until"),

                    rs.getObject(
                            "claim_token",
                            UUID.class
                    ),

                    readInstant(rs, "created_at"),

                    readInstant(rs, "sent_at")
            );

    public NotificationRepository(
            JdbcTemplate jdbcTemplate,
            ExecutionLimits limits) {

        this.limits = limits;
        this.jdbcTemplate = jdbcTemplate;
    }


    public List<NotificationJob> findAll(
            Long incidentId,
            Long settingId,
            NotificationChannel channel,
            NotificationStatus status,
            NotificationEventType eventType,
            int limit,
            int offset) {
        return findAll(incidentId, settingId, channel, status, eventType, limit, offset, null, null);
    }

    public List<NotificationJob> findAll(
            Long incidentId,
            Long settingId,
            NotificationChannel channel,
            NotificationStatus status,
            NotificationEventType eventType,
            int limit,
            int offset, Instant from, Instant to) {

        StringBuilder sql = new StringBuilder(
                """
                SELECT *
                FROM notification_history
                WHERE 1 = 1
                """
        );

        List<Object> parameters =
                new ArrayList<>();

        if (from != null) {
            sql.append(" AND created_at >= ?");
            parameters.add(java.sql.Timestamp.from(from));
        }
        if (to != null) {
            sql.append(" AND created_at < ?");
            parameters.add(java.sql.Timestamp.from(to));
        }

        if (incidentId != null) {

            sql.append(" AND incident_id = ?");

            parameters.add(incidentId);
        }

        if (settingId != null) {

            sql.append(" AND setting_id = ?");

            parameters.add(settingId);
        }

        if (channel != null) {

            sql.append(" AND channel = ?");

            parameters.add(channel.name());
        }

        if (status != null) {

            sql.append(" AND status = ?");

            parameters.add(status.name());
        }

        if (eventType != null) {

            sql.append(" AND event_type = ?");

            parameters.add(eventType.name());
        }

        sql.append(
                """
                 ORDER BY created_at DESC, id DESC
                 LIMIT ? OFFSET ?
                """
        );

        parameters.add(limit);

        parameters.add(offset);

        return jdbcTemplate.query(
                sql.toString(),
                ROW_MAPPER,
                parameters.toArray()
        );
    }


    public Optional<NotificationJob> findById(
            Long notificationId) {

        return jdbcTemplate.query(
                """
                SELECT *
                FROM notification_history
                WHERE id = ?
                """,
                ROW_MAPPER,
                notificationId
        ).stream().findFirst();
    }

    @Transactional
    public Optional<NotificationJob> claimNext() {

        failExpiredExhaustedJobs();

        UUID claimToken = UUID.randomUUID();

        return jdbcTemplate.query(
                """
                WITH candidate AS (

                    SELECT n.id
                    FROM notification_history n

                    WHERE n.attempt_count < ?

                      AND (
                          (
                              n.status = 'PENDING'
                              AND n.next_attempt_at
                                  <= clock_timestamp()
                          )
                          OR
                          (
                              n.status = 'PROCESSING'
                              AND n.locked_until
                                  <= clock_timestamp()
                          )
                      )

                      AND (
                          n.event_type = 'PROBLEM'

                          OR NOT EXISTS (

                              SELECT 1
                              FROM notification_history p

                              WHERE p.incident_id = n.incident_id

                                AND p.setting_id
                                    IS NOT DISTINCT FROM n.setting_id

                                AND p.channel = n.channel

                                AND p.recipient = n.recipient

                                AND p.event_type = 'PROBLEM'

                                AND p.status IN (
                                    'PENDING',
                                    'PROCESSING'
                                )
                          )
                      )

                    ORDER BY n.next_attempt_at, n.id

                    LIMIT 1

                    FOR UPDATE OF n SKIP LOCKED
                )

                UPDATE notification_history n

                SET status = 'PROCESSING',

                    attempt_count = n.attempt_count + 1,

                    last_attempt_at = clock_timestamp(),

                    locked_until = clock_timestamp()
                        + (? * INTERVAL '1 second'),

                    claim_token = ?,

                    error_message = NULL

                FROM candidate

                WHERE n.id = candidate.id

                RETURNING n.*
                """,

                ROW_MAPPER,

                limits.deliveryAttempts(),
                limits.deliveryLeaseSeconds(),
                claimToken

        ).stream().findFirst();
    }

    @Transactional
    public boolean markSent(
            Long notificationId,
            UUID claimToken) {

        int updated = jdbcTemplate.update(
                """
                UPDATE notification_history

                SET status = 'SENT',

                    sent_at = clock_timestamp(),

                    locked_until = NULL,

                    claim_token = NULL,

                    error_message = NULL

                WHERE id = ?

                  AND status = 'PROCESSING'

                  AND claim_token = ?
                """,
                notificationId,
                claimToken
        );

        return updated == 1;
    }

    @Transactional
    public boolean markDeliveryFailed(
            Long notificationId,
            UUID claimToken,
            String errorMessage) {

        int updated = jdbcTemplate.update(
                """
                UPDATE notification_history

                SET status = CASE

                        WHEN attempt_count >= ?
                            THEN 'FAILED'

                        ELSE 'PENDING'

                    END,

                    next_attempt_at = CASE

                        WHEN attempt_count >= ?
                            THEN next_attempt_at

                        WHEN attempt_count = 1
                            THEN clock_timestamp()
                                + INTERVAL '30 seconds'

                        ELSE clock_timestamp()
                            + INTERVAL '60 seconds'

                    END,

                    error_message = LEFT(?, 500),

                    locked_until = NULL,

                    claim_token = NULL

                WHERE id = ?

                  AND status = 'PROCESSING'

                  AND claim_token = ?
                """,

                limits.deliveryAttempts(),
                limits.deliveryAttempts(),
                errorMessage,

                notificationId,

                claimToken
        );

        return updated == 1;
    }

    private void failExpiredExhaustedJobs() {

        jdbcTemplate.update(
                """
                UPDATE notification_history

                SET status = 'FAILED',

                    error_message =
                        CASE WHEN status = 'PENDING' THEN 'Delivery attempt limit reduced'
                             ELSE 'Delivery lease expired after final attempt' END,

                    locked_until = NULL,

                    claim_token = NULL

                WHERE attempt_count >= ?
                  AND (status = 'PENDING' OR
                       (status = 'PROCESSING' AND locked_until <= clock_timestamp()))
                """,
                limits.deliveryAttempts()
        );
    }

    private static Instant readInstant(
            ResultSet rs,
            String column) throws SQLException {

        OffsetDateTime value =
                rs.getObject(
                        column,
                        OffsetDateTime.class
                );

        return value == null
                ? null
                : value.toInstant();
    }
}
