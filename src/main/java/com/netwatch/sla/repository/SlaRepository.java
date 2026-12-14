
package com.netwatch.sla.repository;

import com.netwatch.sla.model.OutageInterval;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import com.netwatch.sla.model.CheckObservation;
import com.netwatch.monitoring.enums.CheckStatus;

import java.util.List;
import java.util.Optional;

@Repository
public class SlaRepository {

    private final JdbcTemplate jdbcTemplate;

    public SlaRepository(JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    public List<OutageInterval> findByCheckId(

            Long checkId,

            Instant periodStart,

            Instant periodEnd) {

        return jdbcTemplate.query(
                """
                SELECT
                    opened_at,
                    resolved_at

                FROM incidents

                WHERE check_id = ?

                  AND trigger_id IS NULL

                  AND opened_at < ?

                  AND (
                      resolved_at IS NULL
                      OR resolved_at > ?
                  )

                ORDER BY opened_at ASC, id ASC
                """,

                (rs, rowNum) -> {

                    OffsetDateTime openedAt =
                            rs.getObject(
                                    "opened_at",
                                    OffsetDateTime.class
                            );

                    OffsetDateTime resolvedAt =
                            rs.getObject(
                                    "resolved_at",
                                    OffsetDateTime.class
                            );

                    return new OutageInterval(

                            openedAt.toInstant(),

                            resolvedAt == null
                                    ? null
                                    : resolvedAt.toInstant()
                    );
                },

                checkId,

                OffsetDateTime.ofInstant(
                        periodEnd,
                        ZoneOffset.UTC
                ),

                OffsetDateTime.ofInstant(
                        periodStart,
                        ZoneOffset.UTC
                )
        );
    }


    public List<CheckObservation> findObservations(

            Long checkId,

            Instant periodStart,

            Instant periodEnd) {

        OffsetDateTime from = OffsetDateTime.ofInstant(
                periodStart,
                ZoneOffset.UTC
        );

        OffsetDateTime to = OffsetDateTime.ofInstant(
                periodEnd,
                ZoneOffset.UTC
        );

        return jdbcTemplate.query(
                """
                WITH previous_result AS (
                    SELECT
                        id,
                        checked_at,
                        status
                    FROM check_results
                    WHERE check_id = ?
                      AND checked_at < ?
                    ORDER BY checked_at DESC, id DESC
                    LIMIT 1
                )
    
                SELECT
                    id,
                    checked_at,
                    status
                FROM previous_result
    
                UNION ALL
    
                SELECT
                    id,
                    checked_at,
                    status
                FROM check_results
                WHERE check_id = ?
                  AND checked_at >= ?
                  AND checked_at < ?
    
                ORDER BY checked_at ASC, id ASC
                """,

                (rs, rowNum) -> new CheckObservation(

                        rs.getLong("id"),

                        rs.getObject(
                                "checked_at",
                                OffsetDateTime.class
                        ).toInstant(),

                        CheckStatus.valueOf(
                                rs.getString("status")
                        )
                ),

                checkId,

                from,

                checkId,

                from,

                to
        );
    }

    public Optional<CheckInfo> findCheckInfo(Long checkId) {

        return jdbcTemplate.query(
                """
                SELECT
                    id,
                    device_id,
                    name,
                    check_type,
                    interval_seconds,
                    enabled
    
                FROM monitoring_checks
    
                WHERE id = ?
                """,

                (rs, rowNum) -> new CheckInfo(

                        rs.getLong("id"),

                        rs.getLong("device_id"),

                        rs.getString("name"),

                        rs.getString("check_type"),

                        rs.getInt("interval_seconds"),

                        rs.getBoolean("enabled")
                ),

                checkId

        ).stream().findFirst();
    }

    public record CheckInfo(

            Long checkId,

            Long deviceId,

            String checkName,

            String checkType,

            int intervalSeconds,

            boolean enabled

    ) { }

}
