package com.netwatch.web.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class DashboardService {

    private final JdbcTemplate jdbcTemplate;

    public DashboardService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public DashboardData load() {
        Summary summary = jdbcTemplate.queryForObject("""
                SELECT
                    (SELECT COUNT(*) FROM devices) AS devices_total,
                    (SELECT COUNT(*) FROM devices WHERE enabled = TRUE) AS devices_enabled,
                    (SELECT COUNT(*) FROM monitoring_checks) AS checks_total,
                    (SELECT COUNT(*) FROM monitoring_checks c
                        JOIN devices d ON d.id = c.device_id
                        WHERE c.enabled = TRUE AND d.enabled = TRUE) AS checks_enabled,
                    (SELECT COUNT(*) FROM incidents WHERE status = 'OPEN') AS incidents_open,
                    (SELECT COUNT(*) FROM incidents WHERE status = 'OPEN' AND severity = 'CRITICAL') AS incidents_critical
                """, (rs, row) -> new Summary(
                rs.getLong("devices_total"), rs.getLong("devices_enabled"),
                rs.getLong("checks_total"), rs.getLong("checks_enabled"),
                rs.getLong("incidents_open"), rs.getLong("incidents_critical")));

        List<IncidentRow> incidents = jdbcTemplate.query("""
                SELECT id, title, severity, status,
                       to_char(opened_at, 'YYYY-MM-DD HH24:MI:SS') AS opened_at_text
                FROM incidents
                ORDER BY opened_at DESC, id DESC
                LIMIT 8
                """, (rs, row) -> new IncidentRow(
                rs.getLong("id"), rs.getString("title"),
                rs.getString("severity"), rs.getString("status"),
                rs.getString("opened_at_text")));

        List<DeviceRow> devices = jdbcTemplate.query("""
                SELECT id, name, host, device_type, enabled
                FROM devices
                ORDER BY id DESC
                LIMIT 8
                """, (rs, row) -> new DeviceRow(
                rs.getLong("id"), rs.getString("name"), rs.getString("host"),
                rs.getString("device_type"), rs.getBoolean("enabled")));

        return new DashboardData(summary, incidents, devices);
    }

    public record Summary(long devicesTotal, long devicesEnabled, long checksTotal,
                          long checksEnabled, long incidentsOpen, long incidentsCritical) {}
    public record IncidentRow(long id, String title, String severity, String status, String openedAt) {}
    public record DeviceRow(long id, String name, String host, String type, boolean enabled) {}
    public record DashboardData(Summary summary, List<IncidentRow> incidents, List<DeviceRow> devices) {}
}
