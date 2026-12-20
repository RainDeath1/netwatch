package com.netwatch.security.session;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Must run after SecurityContextHolderFilter in BOTH security chains.
 * Not a component/bean: register only inside the security chains. */
public final class SessionVersionFilter extends OncePerRequestFilter {
    private final JdbcTemplate jdbcTemplate;

    public SessionVersionFilter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        // Basic authentication later in the chain remains independent of browser sessions.
        if (session == null || authentication == null || !authentication.isAuthenticated()) {
            chain.doFilter(request, response);
            return;
        }

        boolean valid = false;
        if (authentication.getPrincipal() instanceof VersionedUser user) {
            try {
                valid = Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1 FROM users
                            WHERE id = ? AND username = ? AND enabled = TRUE
                              AND security_version = ?
                        )
                        """, Boolean.class, user.getUserId(), user.getUsername(),
                        user.getSecurityVersion()));
            } catch (DataAccessException ex) {
                // Fail closed without invalidating a potentially valid session during a DB outage.
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                return;
            }
        }

        if (valid) {
            chain.doFilter(request, response);
            return;
        }

        // Also invalidate legacy sessions created before versioned authentication was introduced.
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        String path = request.getServletPath();
        if (path.equals("/api") || path.startsWith("/api/")
                || path.equals("/actuator") || path.startsWith("/actuator/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        } else {
            response.sendRedirect(request.getContextPath() + "/login?expired");
        }
    }
}
