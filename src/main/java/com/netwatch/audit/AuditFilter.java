package com.netwatch.audit;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** One event per synchronous HTTP operation. Never serialize a request, response or exception. */
public final class AuditFilter extends OncePerRequestFilter {
    static final String TARGET = AuditFilter.class.getName() + ".target";
    record Target(Long id, String change) {}
    record Op(String action, Long id) {}
    private final JdbcTemplate db;
    public AuditFilter(JdbcTemplate db) { this.db = db; }

    private static final Pattern ROUTE = Pattern.compile(
        "/api/(users|devices|checks|triggers|topology/links|topology/maps|notifications/settings)(?:/([0-9]+))?(?:/([a-z/-]+))?");
    private static final Map<String,String> TYPES = Map.of(
        "users","USER","devices","DEVICE","checks","CHECK","triggers","TRIGGER",
        "topology/links","LINK","topology/maps","MAP","notifications/settings","NOTIFICATION");

    static Op resolve(String method, String path) {
        String key = method + " " + path;
        switch (key) {
            case "POST /login": return new Op("AUTH_LOGIN", null);
            case "POST /logout": return new Op("AUTH_LOGOUT", null);
            case "PUT /api/auth/password": return new Op("USER_PASSWORD_CHANGE", null);
            case "POST /api/topology/discovery/lldp": return new Op("LINK_DISCOVERY", null);
            case "GET /api/audit", "GET /audit": return new Op("AUDIT_READ", null);
        }
        if (!Set.of("POST","PUT","DELETE").contains(method)) return null;
        var match = ROUTE.matcher(path);
        if (!match.matches()) return null;
        String type = TYPES.get(match.group(1));
        Long id = null;
        if (match.group(2) != null) {
            try { id = Long.valueOf(match.group(2)); }
            catch (NumberFormatException ignored) { return null; }
        }
        String suffix = match.group(3);
        if (suffix == null) return new Op(type + switch (method) {
            case "POST" -> "_CREATE";
            case "PUT" -> "_UPDATE";
            default -> "_DELETE";
        }, id);
        String action = switch (type + "/" + suffix) {
            case "USER/roles" -> "USER_ROLE";
            case "USER/password" -> "USER_PASSWORD_RESET";
            case "USER/enabled" -> "USER_ACCESS";
            case "CHECK/severity" -> "CHECK_SEVERITY";
            case "TRIGGER/enabled", "NOTIFICATION/enabled" -> type + "_ACCESS";
            case "DEVICE/snmp-profile" -> method.equals("DELETE") ? "DEVICE_SNMP_DELETE" : "DEVICE_SNMP_UPDATE";
            case "DEVICE/interfaces/discover" -> "DEVICE_DISCOVERY";
            case "DEVICE/metrics/collect" -> "DEVICE_METRICS";
            case "DEVICE/system-metrics/collect" -> "DEVICE_SYSTEM";
            default -> null;
        };
        return action == null ? null : new Op(action,id);
    }

    private static String actor() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a == null || !a.isAuthenticated() || a instanceof AnonymousAuthenticationToken ? null : a.getName();
    }

    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                             FilterChain chain) throws ServletException, IOException {
        String path = req.getServletPath();
        if (path.isEmpty()) path = req.getRequestURI().substring(req.getContextPath().length());
        Op op = resolve(req.getMethod(),path);
        boolean basic = req.getHeader("Authorization") != null;
        if (op == null && !basic) { chain.doFilter(req,res); return; }
        String before = actor();
        boolean completed = false;
        try {
            chain.doFilter(req,res);
            completed = true;
        } finally {
            try {
                int status = completed ? res.getStatus() : 500;
                String name = actor();
                if (name == null) name = before;
                if (basic && status == 401) write("AUTH_BASIC_FAILURE", null, null, null, req, status, false);
                boolean alreadySignedOut = op != null && op.action().equals("AUTH_LOGOUT")
                        && before == null && status / 100 == 3;
                if (op != null && !alreadySignedOut && !(op.action().equals("AUDIT_READ") && status < 400)) {
                    boolean ok = status >= 200 && status < 300;
                    String action = op.action();
                    if (action.equals("AUTH_LOGIN")) {
                        ok = status / 100 == 3 && actor() != null &&
                             Optional.ofNullable(res.getHeader("Location")).orElse("").endsWith("/dashboard");
                        name = ok ? actor() : null;
                        if (!ok && status / 100 == 3) {
                            // Only retain a known username. Never store arbitrary failed input.
                            String candidate = req.getParameter("username");
                            if (candidate != null && candidate.matches("[A-Za-z0-9_.-]{3,100}"))
                                name = db.query("SELECT username FROM users WHERE username=?",
                                    (rs,i) -> rs.getString(1),candidate).stream().findFirst().orElse(null);
                        }
                    }
                    if (action.equals("AUTH_LOGOUT")) ok = before != null && status / 100 == 3;
                    Target target = ok ? (Target)req.getAttribute(TARGET) : null;
                    Long id = op.id() != null ? op.id() : target == null ? null : target.id();
                    write(action,name,id,target == null ? null : target.change(),req,status,ok);
                }
            } catch (RuntimeException ignored) {
                logger.error("NetWatch audit write failed. Check the database and audit_logs schema.");
            }
        }
    }

    private void write(String action, String name, Long id, String change, HttpServletRequest req, int status, boolean ok) {
        String ip = req.getRemoteAddr();
        if (ip != null && !ip.matches("[0-9a-fA-F.:]{1,45}")) ip = null;
        String outcome = ok ? "SUCCESS" : status == 403 ? "DENIED" : "FAILURE";
        db.update("""
            INSERT INTO audit_logs(user_id, username, action, entity_type, entity_id, ip_address, details)
            SELECT u.id, u.username, ?, ?, COALESCE(CAST(? AS bigint),
                CASE WHEN ? = 'USER_PASSWORD_CHANGE' THEN u.id END), ?,
                jsonb_build_object('result', CAST(? AS text), 'status', CAST(? AS int), 'change', CAST(? AS text))
            FROM (VALUES (1)) AS seed(n) LEFT JOIN users u ON u.username = ?
            """,action,action.split("_")[0],id,action,ip,outcome,status,change,name);
    }
}
