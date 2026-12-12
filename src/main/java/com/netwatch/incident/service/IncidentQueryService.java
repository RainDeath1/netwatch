
package com.netwatch.incident.service;

import com.netwatch.incident.dto.IncidentResponse;
import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.incident.enums.IncidentStatus;
import com.netwatch.monitoring.enums.CheckType;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class IncidentQueryService {

    private final JdbcTemplate jdbcTemplate;

    private static final String BASE_QUERY = """
            SELECT
                i.id,
                i.check_id,
                i.trigger_id,

                d.id AS device_id,
                d.name AS device_name,
                d.host AS device_host,

                mc.name AS check_name,
                mc.check_type,

                mt.name AS trigger_name,
                mt.metric_name,
                mt.interface_id,

                CASE
                    WHEN i.trigger_id IS NOT NULL
                        THEN 'TRIGGER'
                    ELSE 'CHECK'
                END AS source_type,

                i.title,
                i.description,
                i.severity,
                i.status,
                i.opened_at,
                i.resolved_at,

                FLOOR(
                    EXTRACT(EPOCH FROM (
                        COALESCE(
                            i.resolved_at,
                            CURRENT_TIMESTAMP
                        ) - i.opened_at
                    ))
                )::bigint AS duration_seconds

            FROM incidents i

            LEFT JOIN monitoring_checks mc
                ON mc.id = i.check_id

            LEFT JOIN metric_triggers mt
                ON mt.id = i.trigger_id

            JOIN devices d
                ON d.id = COALESCE(
                    mc.device_id,
                    mt.device_id
                )

            WHERE 1 = 1
            """;

    private static final RowMapper<IncidentResponse> ROW_MAPPER =
            (rs, rowNum) -> {

                OffsetDateTime resolvedAt =
                        rs.getObject(
                                "resolved_at",
                                OffsetDateTime.class
                        );

                String checkType =
                        rs.getString("check_type");

                return new IncidentResponse(

                        rs.getLong("id"),

                        rs.getObject(
                                "check_id",
                                Long.class
                        ),

                        rs.getLong("device_id"),

                        rs.getString("device_name"),

                        rs.getString("device_host"),

                        rs.getString("check_name"),

                        checkType == null
                                ? null
                                : CheckType.valueOf(checkType),

                        rs.getString("title"),

                        rs.getString("description"),

                        IncidentSeverity.valueOf(
                                rs.getString("severity")
                        ),

                        IncidentStatus.valueOf(
                                rs.getString("status")
                        ),

                        rs.getObject(
                                "opened_at",
                                OffsetDateTime.class
                        ).toInstant(),

                        resolvedAt == null
                                ? null
                                : resolvedAt.toInstant(),

                        rs.getLong("duration_seconds"),

                        rs.getObject(
                                "trigger_id",
                                Long.class
                        ),

                        rs.getString("trigger_name"),

                        rs.getString("metric_name"),

                        rs.getObject(
                                "interface_id",
                                Long.class
                        ),

                        rs.getString("source_type")
                );
            };

    public IncidentQueryService(
            JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    public List<IncidentResponse> findAll(
            IncidentStatus status,
            IncidentSeverity severity,
            Long deviceId,
            int limit,
            int offset) {

        return findAll(
                status,
                severity,
                deviceId,
                null,
                null,
                null,
                limit,
                offset
        );
    }

    public List<IncidentResponse> findAll(
            IncidentStatus status,
            IncidentSeverity severity,
            Long deviceId,
            Long checkId,
            Long triggerId,
            String sourceType,
            int limit,
            int offset) {

        if (limit < 1
                || limit > 500
                || offset < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }

        StringBuilder sql =
                new StringBuilder(BASE_QUERY);

        List<Object> parameters =
                new ArrayList<>();

        if (status != null) {

            sql.append(" AND i.status = ?");

            parameters.add(status.name());
        }

        if (severity != null) {

            sql.append(" AND i.severity = ?");

            parameters.add(severity.name());
        }

        if (deviceId != null) {

            sql.append(" AND d.id = ?");

            parameters.add(deviceId);
        }

        if (checkId != null) {

            sql.append(" AND i.check_id = ?");

            parameters.add(checkId);
        }

        if (triggerId != null) {

            sql.append(" AND i.trigger_id = ?");

            parameters.add(triggerId);
        }

        if (sourceType != null) {

            switch (sourceType) {

                case "CHECK" ->
                        sql.append(
                                " AND i.check_id IS NOT NULL"
                        );

                case "TRIGGER" ->
                        sql.append(
                                " AND i.trigger_id IS NOT NULL"
                        );

                default ->
                        throw new ResponseStatusException(
                                HttpStatus.BAD_REQUEST,
                                "Invalid incident source type"
                        );
            }
        }

        sql.append("""
                 ORDER BY i.opened_at DESC, i.id DESC
                 LIMIT ? OFFSET ?
                """);

        parameters.add(limit);
        parameters.add(offset);

        return jdbcTemplate.query(
                sql.toString(),
                ROW_MAPPER,
                parameters.toArray()
        );
    }

    public IncidentResponse findById(Long id) {

        List<IncidentResponse> incidents =
                jdbcTemplate.query(
                        BASE_QUERY + " AND i.id = ?",
                        ROW_MAPPER,
                        id
                );

        if (incidents.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Incident not found: " + id
            );
        }

        return incidents.getFirst();
    }
}
