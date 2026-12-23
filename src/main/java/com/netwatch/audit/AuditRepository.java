package com.netwatch.audit;

import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.JdbcTemplate;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Repository
public class AuditRepository {
    private final JdbcTemplate db;

    public AuditRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Event(long id, String time, String username, String ip, String action,
                        Long entityId, String result, String status, String change) {}

    public List<Event> search(String username, String category, String result, Instant from, Instant to, int page, int size) {
        var sql = new StringBuilder("""
            SELECT id, created_at, username, ip_address, action, entity_id,
                details->>'result' AS outcome, details->>'status' AS code, details->>'change' AS modification
            FROM audit_logs WHERE TRUE
            """);
        var args = new ArrayList<Object>();
        if (!username.isBlank()) {
            sql.append(" AND strpos(lower(username),lower(?)) > 0");
            args.add(username.strip());
        }
        if (!category.isEmpty()) { sql.append(" AND entity_type=?"); args.add(category); }
        if (!result.isEmpty()) { sql.append(" AND details->>'result'=?"); args.add(result); }
        if (from != null) { sql.append(" AND created_at>=?"); args.add(Timestamp.from(from)); }
        if (to != null) { sql.append(" AND created_at<?"); args.add(Timestamp.from(to)); }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?");
        args.add(size+1);
        args.add((long)size*page);
        return db.query(sql.toString(), (rs,i) -> new Event(rs.getLong("id"),
                rs.getTimestamp("created_at").toInstant().toString(),rs.getString("username"),rs.getString("ip_address"),
                rs.getString("action"),rs.getObject("entity_id",Long.class),rs.getString("outcome"),
                rs.getString("code"),rs.getString("modification")), args.toArray());
    }
}
