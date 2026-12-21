package com.netwatch.security.config;

import com.netwatch.audit.AuditFilter;
import com.netwatch.security.session.SessionVersionFilter;
import com.netwatch.security.session.VersionedUser;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringJUnitWebConfig(SecurityConfigurationTest.Fixture.class)
class SecurityConfigurationTest {

    @TestConfiguration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import(SecurityConfiguration.class)
    static class Fixture {
        @Bean
        JdbcTemplate jdbcTemplate() {
            JdbcTemplate db = mock(JdbcTemplate.class);
            // Only revision 1 represents a current session.
            when(db.queryForObject(anyString(), eq(Boolean.class), eq(7L),
                    eq("test-user"), eq(1L))).thenReturn(true);
            return db;
        }
    }

    @Autowired WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") Filter security;
    @Autowired List<SecurityFilterChain> chains;

    @Test
    void configurationIsNotShadowedByAnotherClass() throws Exception {
        Class<?> type = SecurityConfiguration.class;
        String path = type.getName().replace('.', '/') + ".class";
        var resources = Collections.list(type.getClassLoader().getResources(path));
        assertEquals(1, resources.size(), () -> "Check src/test for a duplicate: " + resources);
    }

    @Test
    void bothChainsIncludeAuditSessionAndCsrfFilters() {
        assertEquals(2, chains.size());
        for (var chain : chains) {
            for (var expected : List.of(AuditFilter.class, SessionVersionFilter.class, CsrfFilter.class)) {
                assertEquals(1L, chain.getFilters().stream().filter(expected::isInstance).count(),
                        expected.getSimpleName());
            }
        }
    }

    @ParameterizedTest(name = "{0} GET {1} -> {2}")
    @CsvSource({
        "ANONYMOUS, /actuator/health, 204",
        "ANONYMOUS, /api/devices, 401",
        "ANONYMOUS, /login, 204",
        "VIEWER, /dashboard, 204",
        "VIEWER, /api/devices, 204",
        "VIEWER, /notifications, 403",
        "OPERATOR, /notifications, 204",
        "ADMIN, /notifications, 204",
        "VIEWER, /api/notifications/history, 403",
        "OPERATOR, /api/notifications/history, 204",
        "OPERATOR, /api/notifications/settings, 403",
        "ADMIN, /api/notifications/settings, 204",
        "OPERATOR, /audit, 403",
        "ADMIN, /audit, 204",
        "OPERATOR, /api/audit, 403",
        "ADMIN, /api/audit, 204",
        "VIEWER, /users, 403",
        "ADMIN, /users, 204",
        "OPERATOR, /api/users, 403",
        "ADMIN, /api/users, 204",
        "ADMIN, /api/unmapped-test-route, 403"
    })
    void readAccess(String role, String path, int expected) throws Exception {
        var session = role.equals("ANONYMOUS") ? null : session(role, 1);
        assertEquals(expected, send("GET", path, session, null).getStatus());
    }

    @ParameterizedTest(name = "{0} {1} {2} -> {3}")
    @CsvSource({
        "VIEWER, POST, /api/devices, 403",
        "OPERATOR, POST, /api/devices, 204",
        "OPERATOR, DELETE, /api/devices/42, 403",
        "ADMIN, DELETE, /api/devices/42, 204"
    })
    void writeAccessWithValidCsrf(String role, String method, String path, int expected)
            throws Exception {
        var session = session(role, 1);
        var token = csrf(session);
        assertEquals(expected, send(method, path, session, token).getStatus());
    }

    @Test
    void missingCsrfBlocksEvenAnAdminWrite() throws Exception {
        assertEquals(403, send("POST", "/api/devices", session("ADMIN", 1), null).getStatus());
    }

    @Test
    void anonymousDashboardRedirectsToLogin() throws Exception {
        var response = send("GET", "/dashboard", null, null);
        assertEquals(302, response.getStatus());
        assertTrue(response.getRedirectedUrl().endsWith("/login"));
    }

    @Test
    void missingLogoutTokenKeepsLiveSession() throws Exception {
        var session = session("ADMIN", 1);
        var response = send("POST", "/logout", session, null);
        assertEquals(403, response.getStatus());
        assertEquals("csrf", response.getHeader("X-NetWatch-Logout"));
        assertFalse(session.isInvalid());
        assertEquals(204, send("GET", "/dashboard", session, null).getStatus());
    }

    @Test
    void logoutWithoutSessionRedirectsToExpiredPage() throws Exception {
        var response = send("POST", "/logout", null, null);
        assertEquals(302, response.getStatus());
        assertEquals("/login?expired", response.getRedirectedUrl());
    }

    @Test
    void validLogoutInvalidatesSession() throws Exception {
        var session = session("OPERATOR", 1);
        var response = send("POST", "/logout", session, csrf(session));
        assertEquals(302, response.getStatus());
        assertTrue(response.getRedirectedUrl().endsWith("/login?logout"));
        assertTrue(session.isInvalid());
    }

    @Test
    void revokedSessionIsRejectedOnBothChains() throws Exception {
        var api = session("ADMIN", 0);
        assertEquals(401, send("GET", "/api/devices", api, null).getStatus());
        assertTrue(api.isInvalid());
        var web = session("ADMIN", 0);
        assertEquals("/login?expired", send("GET", "/dashboard", web, null).getRedirectedUrl());
        assertTrue(web.isInvalid());
    }

    private MockHttpSession session(String role, long revision) {
        var user = new VersionedUser(7L, revision, "test-user", "unused", true,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        var auth = UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities());
        var session = new MockHttpSession(context.getServletContext());
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(auth));
        return session;
    }

    private String csrf(MockHttpSession session) throws Exception {
        var response = send("GET", "/api/auth/csrf", session, null);
        assertEquals(204, response.getStatus());
        String token = response.getHeader("X-Test-Csrf");
        assertNotNull(token);
        return token;
    }

    // 204 means the request passed all filters. No real controller or device is called.
    private MockHttpServletResponse send(String method, String path, MockHttpSession session,
                                         String token) throws Exception {
        var request = new MockHttpServletRequest(context.getServletContext(), method, path);
        request.setServletPath(path);
        if (session != null) request.setSession(session);
        if (token != null) request.addHeader("X-CSRF-TOKEN", token);
        var response = new MockHttpServletResponse();
        security.doFilter(request, response, (req, res) -> {
            var http = (HttpServletResponse) res;
            if (path.equals("/api/auth/csrf")) {
                var csrf = (CsrfToken) req.getAttribute(CsrfToken.class.getName());
                http.setHeader("X-Test-Csrf", csrf.getToken());
            }
            http.setStatus(204);
        });
        return response;
    }
}
