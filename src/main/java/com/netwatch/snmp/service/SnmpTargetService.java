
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
}
