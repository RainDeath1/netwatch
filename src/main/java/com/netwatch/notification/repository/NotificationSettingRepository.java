
package com.netwatch.notification.repository;

import com.netwatch.incident.enums.IncidentSeverity;

import com.netwatch.notification.dto.NotificationSettingRequest;
import com.netwatch.notification.entity.NotificationSetting;
import com.netwatch.notification.enums.NotificationChannel;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;

import java.util.List;
import java.util.Optional;

@Repository
public class NotificationSettingRepository {

    private final JdbcTemplate jdbcTemplate;

    private static final RowMapper<NotificationSetting> ROW_MAPPER =
            (rs, rowNum) -> new NotificationSetting(

                    rs.getLong("id"),

                    rs.getString("name"),

                    NotificationChannel.valueOf(
                            rs.getString("channel")
                    ),

                    rs.getString("recipient"),

                    IncidentSeverity.valueOf(
                            rs.getString("min_severity")
                    ),

                    rs.getBoolean("enabled"),

                    rs.getBoolean("notify_on_recovery"),

                    rs.getObject(
                            "created_at",
                            OffsetDateTime.class
                    ).toInstant()
            );

    public NotificationSettingRepository(
            JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    public NotificationSetting create(
            NotificationSettingRequest request) {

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
                RETURNING *
                """,

                ROW_MAPPER,

                request.name().trim(),

                request.channel().name(),

                request.recipient().trim(),

                request.minSeverity().name(),

                request.enabled(),

                request.notifyOnRecovery()
        );
    }

    public Optional<NotificationSetting> findById(
            Long id) {

        return jdbcTemplate.query(
                """
                SELECT *
                FROM notification_settings
                WHERE id = ?
                """,
                ROW_MAPPER,
                id
        ).stream().findFirst();
    }

    public List<NotificationSetting> findAll(
            Boolean enabled,
            int limit,
            int offset) {

        if (enabled == null) {

            return jdbcTemplate.query(
                    """
                    SELECT *
                    FROM notification_settings
                    ORDER BY id
                    LIMIT ? OFFSET ?
                    """,
                    ROW_MAPPER,
                    limit,
                    offset
            );
        }

        return jdbcTemplate.query(
                """
                SELECT *
                FROM notification_settings
                WHERE enabled = ?
                ORDER BY id
                LIMIT ? OFFSET ?
                """,
                ROW_MAPPER,
                enabled,
                limit,
                offset
        );
    }

    public Optional<NotificationSetting> update(
            Long id,
            NotificationSettingRequest request) {

        return jdbcTemplate.query(
                """
                UPDATE notification_settings

                SET name = ?,

                    min_severity = ?,

                    enabled = ?,

                    notify_on_recovery = ?

                WHERE id = ?

                RETURNING *
                """,

                ROW_MAPPER,

                request.name().trim(),

                request.minSeverity().name(),

                request.enabled(),

                request.notifyOnRecovery(),

                id

        ).stream().findFirst();
    }

    public Optional<NotificationSetting> setEnabled(
            Long id,
            boolean enabled) {

        return jdbcTemplate.query(
                """
                UPDATE notification_settings

                SET enabled = ?

                WHERE id = ?

                RETURNING *
                """,

                ROW_MAPPER,

                enabled,

                id

        ).stream().findFirst();
    }
}
