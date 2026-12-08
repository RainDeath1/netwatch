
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
                d.id AS device_id,
                d.name AS device_name,
                d.host AS device_host,
                mc.name AS check_name,
                mc.check_type,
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
            JOIN monitoring_checks mc
                ON mc.id = i.check_id
            JOIN devices d
                ON d.id = mc.device_id
            WHERE 1 = 1
            """;

    private static final RowMapper<IncidentResponse> ROW_MAPPER =
            (rs, rowNum) -> {

                OffsetDateTime resolvedAt =
                        rs.getObject(
                                "resolved_at",
                                OffsetDateTime.class
                        );

                return new IncidentResponse(
                        rs.getLong("id"),
                        rs.getLong("check_id"),
                        rs.getLong("device_id"),
                        rs.getString("device_name"),
                        rs.getString("device_host"),
                        rs.getString("check_name"),
                        CheckType.valueOf(
                                rs.getString("check_type")
                        ),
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
                        rs.getLong("duration_seconds")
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

        if (limit < 1 || limit > 500 || offset < 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid pagination parameters"
            );
        }

        StringBuilder sql =
                new StringBuilder(BASE_QUERY);

        List<Object> parameters = new ArrayList<>();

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
