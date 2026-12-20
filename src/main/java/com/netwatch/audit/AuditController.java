package com.netwatch.audit;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class AuditController {
    private final JdbcTemplate db;
    public AuditController(JdbcTemplate db) { this.db = db; }

    private void requireAdmin(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth.getAuthorities().stream()
                .noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority())))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping("/audit")
    public String page(Authentication auth, Model model) {
        requireAdmin(auth);
        model.addAttribute("activePage","audit");
        model.addAttribute("username",auth.getName());
        model.addAttribute("roles","ADMIN");
        model.addAttribute("isAdmin",true);
        model.addAttribute("canEdit",true);
        return "audit";
    }

    public record Event(long id, String time, String username, String ip, String action,
                        Long entityId, String result, String status, String change) {}
    public record Page(List<Event> items, int page, boolean hasNext) {}

    @GetMapping("/api/audit")
    @ResponseBody
    public Page list(Authentication auth,
            @RequestParam(defaultValue="") String username,
            @RequestParam(defaultValue="") String category,
            @RequestParam(defaultValue="") String result,
            @RequestParam(required=false) Instant from,
            @RequestParam(required=false) Instant to,
            @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size) {
        requireAdmin(auth);
        if (size < 1 || size > 100 || page < 0 || page > 1000000 || username.length()>100
                || !Set.of("","AUTH","USER","DEVICE","CHECK","TRIGGER","MAP","LINK","NOTIFICATION","AUDIT").contains(category)
                || !Set.of("","SUCCESS","DENIED","FAILURE").contains(result)
                || (from != null && to != null && !from.isBefore(to)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid audit filters");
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
        var events = db.query(sql.toString(), (rs,i) -> new Event(rs.getLong("id"),
                rs.getTimestamp("created_at").toInstant().toString(),rs.getString("username"),rs.getString("ip_address"),
                rs.getString("action"),rs.getObject("entity_id",Long.class),rs.getString("outcome"),
                rs.getString("code"),rs.getString("modification")), args.toArray());
        return new Page(events.subList(0,Math.min(events.size(),size)),page,events.size()>size);
    }
}
