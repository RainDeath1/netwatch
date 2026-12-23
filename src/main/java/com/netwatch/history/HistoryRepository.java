package com.netwatch.history;

import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import com.netwatch.history.HistoryData.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Repository
public class HistoryRepository {
    private final JdbcTemplate jdbc;

    public HistoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean deviceExists(long id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM devices WHERE id=?)", Boolean.class, id));
    }

    public boolean interfaceExists(long deviceId, long interfaceId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM network_interfaces WHERE id=? AND device_id=?)",
                Boolean.class, interfaceId, deviceId));
    }

    public List<String> metricNames(long deviceId, Long interfaceId) {
        return jdbc.queryForList("""
                SELECT DISTINCT metric_name FROM metrics
                WHERE device_id = ? AND interface_id IS NOT DISTINCT FROM CAST(? AS bigint)
                ORDER BY metric_name
                """, String.class, deviceId, interfaceId);
    }

    public record Samples(List<Bucket> buckets, String unit, BigDecimal latest) {}

    public Samples samples(long deviceId, Long interfaceId, String name,
                           OffsetDateTime from, OffsetDateTime to, long step) {
        String filter = """
                FROM metrics WHERE device_id = ?
                  AND interface_id IS NOT DISTINCT FROM CAST(? AS bigint)
                  AND metric_name = ? AND collected_at >= ? AND collected_at < ?
                  AND metric_value IS NOT NULL
                """;
        var buckets = jdbc.query("""
                SELECT date_bin(make_interval(secs => CAST(? AS double precision)),
                                collected_at, CAST(? AS timestamptz)) AS bucket,
                       min(collected_at) AS first_at, max(collected_at) AS last_at,
                       min(metric_value) AS low, max(metric_value) AS high,
                       avg(metric_value) AS mean, count(*) AS n
                """ + filter + " GROUP BY 1 ORDER BY 1",
                (rs, n) -> new Bucket(rs.getObject("bucket", OffsetDateTime.class),
                        rs.getObject("first_at", OffsetDateTime.class),
                        rs.getObject("last_at", OffsetDateTime.class),
                        rs.getBigDecimal("low"), rs.getBigDecimal("high"),
                        rs.getBigDecimal("mean"), rs.getLong("n")),
                step, from, deviceId, interfaceId, name, from, to);
        var last = jdbc.query("SELECT metric_value, unit " + filter +
                " ORDER BY collected_at DESC, id DESC LIMIT 1",
                (rs, n) -> new Samples(buckets, rs.getString("unit"), rs.getBigDecimal("metric_value")),
                deviceId, interfaceId, name, from, to);
        return last.isEmpty() ? new Samples(buckets, null, null) : last.getFirst();
    }

    public List<IncidentRow> incidents(OffsetDateTime from, OffsetDateTime to, Long deviceId,
                                       String status, String severity, int limit, int offset) {
        // V21 guarantees that exactly one of check_id and trigger_id is set.
        var sql = new StringBuilder("""
                SELECT i.id, i.title, d.name AS device_name, COALESCE(c.device_id, t.device_id) AS device_id,
                       CASE WHEN i.trigger_id IS NULL THEN 'CHECK' ELSE 'TRIGGER' END AS source_type,
                       i.severity, i.status, i.opened_at, i.resolved_at,
                       GREATEST(0, CAST(floor(extract(epoch FROM
                           (COALESCE(i.resolved_at, CURRENT_TIMESTAMP) - i.opened_at))) AS bigint)) AS duration_seconds
                FROM incidents i
                LEFT JOIN monitoring_checks c ON c.id = i.check_id
                LEFT JOIN metric_triggers t ON t.id = i.trigger_id
                LEFT JOIN devices d ON d.id = COALESCE(c.device_id, t.device_id)
                WHERE TRUE
                """);
        var args = new ArrayList<Object>();
        if (from != null) {
            sql.append(" AND (i.resolved_at IS NULL OR i.resolved_at > ?)");
            args.add(from);
        }
        if (to != null) { sql.append(" AND i.opened_at < ?"); args.add(to); }
        if (deviceId != null) { sql.append(" AND d.id = ?"); args.add(deviceId); }
        if (status != null) { sql.append(" AND i.status = ?"); args.add(status); }
        if (severity != null) { sql.append(" AND i.severity = ?"); args.add(severity); }
        sql.append(" ORDER BY i.opened_at DESC, i.id DESC LIMIT ? OFFSET ?");
        args.add(limit);
        args.add(offset);
        return jdbc.query(sql.toString(), (rs, n) -> new IncidentRow(
                rs.getLong("id"), rs.getString("title"), rs.getString("device_name"),
                rs.getObject("device_id", Long.class), rs.getString("source_type"),
                rs.getString("severity"), rs.getString("status"),
                rs.getObject("opened_at", OffsetDateTime.class),
                rs.getObject("resolved_at", OffsetDateTime.class), rs.getLong("duration_seconds")),
                args.toArray());
    }
}
