
package com.netwatch.trigger.repository;

import com.netwatch.incident.enums.IncidentSeverity;

import com.netwatch.trigger.entity.MetricTrigger;
import com.netwatch.trigger.entity.MetricTrigger.Definition;
import com.netwatch.trigger.enums.TriggerOperator;
import com.netwatch.trigger.enums.TriggerState;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.time.ZoneOffset;

import java.util.List;
import java.util.Optional;

@Repository
public class TriggerRepository {

    private final JdbcTemplate jdbcTemplate;

    private static final RowMapper<MetricTrigger> ROW_MAPPER =
            (rs, rowNum) -> new MetricTrigger(

                    rs.getLong("id"),

                    rs.getLong("device_id"),

                    rs.getObject(
                            "interface_id",
                            Long.class
                    ),

                    rs.getString("name"),

                    rs.getString("description"),

                    rs.getString("metric_name"),

                    TriggerOperator.valueOf(
                            rs.getString("comparison_operator")
                    ),

                    rs.getBigDecimal("threshold_value"),

                    rs.getBigDecimal("recovery_value"),

                    IncidentSeverity.valueOf(
                            rs.getString("severity")
                    ),

                    rs.getInt("required_samples"),

                    rs.getInt("recovery_samples"),

                    rs.getBoolean("enabled"),

                    TriggerState.valueOf(
                            rs.getString("state")
                    ),

                    rs.getInt("breach_count"),

                    rs.getInt("recovery_count"),

                    rs.getObject(
                            "last_metric_id",
                            Long.class
                    ),

                    readInstant(
                            rs,
                            "last_metric_collected_at"
                    ),

                    rs.getBigDecimal("last_value"),

                    readInstant(
                            rs,
                            "last_evaluated_at"
                    ),

                    readInstant(
                            rs,
                            "created_at"
                    ),

                    readInstant(
                            rs,
                            "updated_at"
                    )
            );

    public TriggerRepository(
            JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    public MetricTrigger create(
            Definition definition) {

        return jdbcTemplate.queryForObject(
                """
                INSERT INTO metric_triggers (
                    device_id,
                    interface_id,
                    name,
                    description,
                    metric_name,
                    comparison_operator,
                    threshold_value,
                    recovery_value,
                    severity,
                    required_samples,
                    recovery_samples,
                    enabled
                )
                VALUES (
                    ?, ?, ?, ?, ?, ?,
                    ?, ?, ?, ?, ?, ?
                )
                RETURNING *
                """,

                ROW_MAPPER,

                definition.deviceId(),
                definition.interfaceId(),
                definition.name(),
                definition.description(),
                definition.metricName(),
                definition.comparisonOperator().name(),
                definition.thresholdValue(),
                definition.recoveryValue(),
                definition.severity().name(),
                definition.requiredSamples(),
                definition.recoverySamples(),
                definition.enabled()
        );
    }

    public Optional<MetricTrigger> findById(
            Long triggerId) {

        return jdbcTemplate.query(
                """
                SELECT *
                FROM metric_triggers
                WHERE id = ?
                """,
                ROW_MAPPER,
                triggerId
        ).stream().findFirst();
    }

    public List<MetricTrigger> findAll(
            Long deviceId,
            int limit,
            int offset) {

        if (limit < 1 || limit > 500 || offset < 0) {

            throw new IllegalArgumentException(
                    "Invalid pagination parameters"
            );
        }

        if (deviceId == null) {

            return jdbcTemplate.query(
                    """
                    SELECT *
                    FROM metric_triggers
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
                FROM metric_triggers
                WHERE device_id = ?
                ORDER BY id
                LIMIT ? OFFSET ?
                """,
                ROW_MAPPER,
                deviceId,
                limit,
                offset
        );
    }

    public List<Long> findEnabledIds() {

        return jdbcTemplate.query(
                """
                SELECT mt.id
                FROM metric_triggers mt
                JOIN devices d
                    ON d.id = mt.device_id
                WHERE mt.enabled = TRUE
                  AND d.enabled = TRUE
                ORDER BY mt.id
                """,
                (rs, rowNum) -> rs.getLong("id")
        );
    }

    @Transactional(
            propagation = Propagation.MANDATORY
    )
    public Optional<MetricTrigger> findByIdForUpdate(
            Long triggerId) {

        return jdbcTemplate.query(
                """
                SELECT *
                FROM metric_triggers
                WHERE id = ?
                FOR UPDATE
                """,
                ROW_MAPPER,
                triggerId
        ).stream().findFirst();
    }


    @Transactional(propagation = Propagation.MANDATORY)
    public MetricTrigger updateConfiguration(
            Long triggerId,
            Definition definition) {

        return jdbcTemplate.queryForObject(
                """
                UPDATE metric_triggers
                SET name = ?,
                    description = ?,
                    comparison_operator = ?,
                    threshold_value = ?,
                    recovery_value = ?,
                    severity = ?,
                    required_samples = ?,
                    recovery_samples = ?,
                    enabled = ?,
                    updated_at = clock_timestamp()
                WHERE id = ?
                RETURNING *
                """,
                ROW_MAPPER,
                definition.name(),
                definition.description(),
                definition.comparisonOperator().name(),
                definition.thresholdValue(),
                definition.recoveryValue(),
                definition.severity().name(),
                definition.requiredSamples(),
                definition.recoverySamples(),
                definition.enabled(),
                triggerId
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public MetricTrigger resetEvaluation(Long triggerId) {

        return jdbcTemplate.queryForObject(
                """
                UPDATE metric_triggers
                SET state = 'NORMAL',
                    breach_count = 0,
                    recovery_count = 0,
                    last_metric_id = NULL,
                    last_metric_collected_at = clock_timestamp(),
                    last_value = NULL,
                    last_evaluated_at = NULL,
                    updated_at = clock_timestamp()
                WHERE id = ?
                RETURNING *
                """,
                ROW_MAPPER,
                triggerId
        );
    }


    public boolean isDeviceEnabled(Long deviceId) {

        Boolean enabled = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1
                    FROM devices
                    WHERE id = ?
                      AND enabled = TRUE
                )
                """,
                Boolean.class,
                deviceId
        );

        return Boolean.TRUE.equals(enabled);
    }

    public List<MetricSample> findNewSamples(
            MetricTrigger trigger,
            int limit) {

        Instant cursorTime =
                trigger.lastMetricCollectedAt() == null
                        ? trigger.createdAt()
                        : trigger.lastMetricCollectedAt();

        long cursorId =
                trigger.lastMetricId() == null
                        ? Long.MAX_VALUE
                        : trigger.lastMetricId();

        return jdbcTemplate.query(
                """
                SELECT
                    id,
                    metric_value,
                    collected_at
                FROM metrics
                WHERE device_id = ?
                  AND interface_id IS NOT DISTINCT FROM CAST(? AS BIGINT)
                  AND metric_name = ?
                  AND (collected_at, id) > (?, ?)
                ORDER BY collected_at ASC, id ASC
                LIMIT ?
                """,
                (rs, rowNum) -> new MetricSample(
                        rs.getLong("id"),
                        rs.getBigDecimal("metric_value"),
                        readInstant(rs, "collected_at")
                ),
                trigger.deviceId(),
                trigger.interfaceId(),
                trigger.metricName(),
                cursorTime.atOffset(ZoneOffset.UTC),
                cursorId,
                limit
        );
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void saveEvaluation(
            Long triggerId,
            TriggerState state,
            int breachCount,
            int recoveryCount,
            MetricSample sample) {

        int updated = jdbcTemplate.update(
                """
                UPDATE metric_triggers
                SET state = ?,
                    breach_count = ?,
                    recovery_count = ?,
                    last_metric_id = ?,
                    last_metric_collected_at = ?,
                    last_value = ?,
                    last_evaluated_at = clock_timestamp(),
                    updated_at = clock_timestamp()
                WHERE id = ?
                """,
                state.name(),
                breachCount,
                recoveryCount,
                sample.id(),
                sample.collectedAt().atOffset(ZoneOffset.UTC),
                sample.value(),
                triggerId
        );

        if (updated != 1) {

            throw new IllegalStateException(
                    "Unable to save trigger evaluation"
            );
        }
    }

    public record MetricSample(
            Long id,
            BigDecimal value,
            Instant collectedAt
    ) { }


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
