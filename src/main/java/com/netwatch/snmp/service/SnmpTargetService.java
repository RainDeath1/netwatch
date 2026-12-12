
package com.netwatch.snmp.service;

import com.netwatch.probe.model.ProbeTarget;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class SnmpTargetService {

    private final JdbcTemplate jdbcTemplate;

    public SnmpTargetService(JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    public ProbeTarget findTarget(
            Long deviceId,
            Long checkId) {

        List<ProbeTarget> targets = jdbcTemplate.query(
                """
                SELECT
                    d.id AS device_id,
                    d.host,
                    c.port,
                    c.timeout_ms
                FROM monitoring_checks c
                JOIN devices d
                    ON d.id = c.device_id
                WHERE d.id = ?
                  AND c.id = ?
                  AND c.check_type = 'SNMP'
                  AND c.enabled = TRUE
                  AND d.enabled = TRUE
                """,
                (rs, rowNum) -> new ProbeTarget(
                        rs.getString("host"),
                        rs.getObject("port", Integer.class),
                        null,
                        rs.getInt("timeout_ms"),
                        rs.getLong("device_id")
                ),
                deviceId,
                checkId
        );

        if (targets.isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Enabled SNMP check not found"
            );
        }

        return targets.getFirst();
    }

    public List<ScheduledTarget> findScheduledTargets() {

        return jdbcTemplate.query(
                """
                SELECT
                    d.id AS device_id,
                    MIN(c.id) AS check_id
                FROM devices d
                JOIN monitoring_checks c
                    ON c.device_id = d.id
                JOIN snmp_profiles p
                    ON p.device_id = d.id
                WHERE d.enabled = TRUE
                  AND c.enabled = TRUE
                  AND c.check_type = 'SNMP'
                  AND p.enabled = TRUE
                  AND EXISTS (
                      SELECT 1
                      FROM network_interfaces ni
                      WHERE ni.device_id = d.id
                  )
                GROUP BY d.id
                HAVING COUNT(*) = 1
                ORDER BY d.id
                """,
                (rs, rowNum) -> new ScheduledTarget(
                        rs.getLong("device_id"),
                        rs.getLong("check_id")
                )
        );
    }

    public record ScheduledTarget(
            Long deviceId,
            Long checkId
    ) {}

    public List<ScheduledTarget> findDiscoveryTargets() {

        return jdbcTemplate.query(
                """
                SELECT
                    d.id AS device_id,
                    MIN(c.id) AS check_id
                FROM devices d
                JOIN monitoring_checks c
                    ON c.device_id = d.id
                JOIN snmp_profiles p
                    ON p.device_id = d.id
                WHERE d.enabled = TRUE
                  AND c.enabled = TRUE
                  AND c.check_type = 'SNMP'
                  AND p.enabled = TRUE
                GROUP BY d.id
                HAVING COUNT(*) = 1
                ORDER BY d.id
                """,
                (rs, rowNum) -> new ScheduledTarget(
                        rs.getLong("device_id"),
                        rs.getLong("check_id")
                )
        );
    }
}
