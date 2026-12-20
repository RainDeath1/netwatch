package com.netwatch.web.integration;

import com.netwatch.security.support.AuthenticatedApiTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@Import(AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"netwatch.scheduler.enabled=false", "netwatch.security.bootstrap.enabled=false"})
class DashboardIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("netwatch_dashboard_test").withUsername("test").withPassword("test");
    private static final String ADMIN = "netwatch-functional-test-admin";
    private static final String PASSWORD = "NetWatch-Functional-Test-2026!";
    @LocalServerPort private int port;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void shouldRedirectAnonymousToLogin() throws Exception {
        assertRedirect(new Browser().get("/dashboard"), "/login");
    }

    @Test
    void shouldOpenDashboardAfterLogin() throws Exception {
        Browser browser = new Browser();
        browser.login(ADMIN, PASSWORD);
        HttpResponse<String> page = browser.get("/dashboard");
        assertEquals(200, page.statusCode(), page.body());
        assertTrue(page.body().contains("NetWatch — Dashboard"));
        assertTrue(page.body().contains(ADMIN));
        assertTrue(page.body().contains("data-testid=\"admin-menu\""));
        assertTrue(page.body().contains("name=\"_csrf\""));
    }

    @Test
    void shouldRedirectHomeToDashboard() throws Exception {
        Browser browser = new Browser();
        browser.login(ADMIN, PASSWORD);
        assertRedirect(browser.get("/"), "/dashboard");
    }

    @Test
    void shouldServeDashboardStyles() throws Exception {
        HttpResponse<String> response = new Browser().get("/css/dashboard.css");
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains(".app-shell"));
    }

    @Test
    void shouldRenderRealDatabaseData() throws Exception {
        Long enabledDevice = jdbcTemplate.queryForObject("""
                INSERT INTO devices (name, host, device_type, enabled)
                VALUES ('Dashboard Fixture Enabled', '127.0.0.1', 'SERVER', TRUE) RETURNING id
                """, Long.class);
        Long disabledDevice = jdbcTemplate.queryForObject("""
                INSERT INTO devices (name, host, device_type, enabled)
                VALUES ('Dashboard Fixture Disabled', '127.0.0.2', 'SERVER', FALSE) RETURNING id
                """, Long.class);
        Long check = jdbcTemplate.queryForObject("""
                INSERT INTO monitoring_checks (device_id, name, check_type, port, enabled)
                VALUES (?, 'Dashboard TCP', 'TCP', 8080, TRUE) RETURNING id
                """, Long.class, enabledDevice);
        jdbcTemplate.update("""
                INSERT INTO monitoring_checks (device_id, name, check_type, port, enabled)
                VALUES (?, 'Dashboard Disabled Device TCP', 'TCP', 8080, TRUE)
                """, disabledDevice);
        jdbcTemplate.update("""
                INSERT INTO incidents (check_id, title, description, severity, status, opened_at, resolved_at)
                VALUES (?, 'Dashboard Critical Fixture', 'Test incident', 'CRITICAL', 'OPEN', CURRENT_TIMESTAMP, NULL)
                """, check);
        jdbcTemplate.update("""
                INSERT INTO incidents (check_id, title, description, severity, status, opened_at, resolved_at)
                VALUES (?, 'Dashboard Resolved Fixture', 'Test incident', 'MINOR', 'RESOLVED', CURRENT_TIMESTAMP - INTERVAL '2 minutes', CURRENT_TIMESTAMP)
                """, check);
        Browser browser = new Browser();
        browser.login(ADMIN, PASSWORD);
        HttpResponse<String> page = browser.get("/dashboard");
        assertEquals(200, page.statusCode(), page.body());
        assertCount(page.body(), "devices-total", 2);
        assertCount(page.body(), "checks-enabled", 1);
        assertCount(page.body(), "incidents-open", 1);
        assertCount(page.body(), "incidents-critical", 1);
        assertTrue(page.body().contains("Dashboard Fixture Enabled"));
        assertTrue(page.body().contains("Dashboard Fixture Disabled"));
        assertTrue(page.body().contains("Dashboard Critical Fixture"));
        assertTrue(page.body().contains("Dashboard Resolved Fixture"));
    }

    @Test
    void shouldAllowViewerWithoutAdminMenu() throws Exception {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO users (username, email, password_hash, full_name, enabled)
                VALUES ('dashboard-viewer', 'dashboard-viewer@example.test', ?, 'Dashboard Viewer', TRUE) RETURNING id
                """, Long.class, passwordEncoder.encode(PASSWORD));
        jdbcTemplate.update("""
                INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = 'ROLE_VIEWER'
                """, id);
        Browser browser = new Browser();
        browser.login("dashboard-viewer", PASSWORD);
        HttpResponse<String> page = browser.get("/dashboard");
        assertEquals(200, page.statusCode(), page.body());
        assertTrue(page.body().contains("dashboard-viewer"));
        assertFalse(page.body().contains("data-testid=\"admin-menu\""));
        assertFalse(page.body().contains("Swagger API"));
    }

    private void assertCount(String html, String name, long expected) {
        assertTrue(Pattern.compile("data-testid=\"" + Pattern.quote(name) + "\">\\s*" + expected + "\\s*</strong>")
                .matcher(html).find(), "Unexpected count: " + name);
    }

    private void assertRedirect(HttpResponse<String> response, String path) {
        assertEquals(302, response.statusCode(), response.body());
        assertEquals(path, URI.create(response.headers().firstValue("Location").orElseThrow()).getPath());
    }

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + path); }
    private String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }

    private final class Browser {
        private final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(10)).build();
        HttpResponse<String> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(15)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }
        void login(String username, String password) throws Exception {
            HttpResponse<String> page = get("/login");
            assertEquals(200, page.statusCode(), page.body());
            Matcher input = Pattern.compile("<input\\b[^>]*\\bname=\"_csrf\"[^>]*>").matcher(page.body());
            assertTrue(input.find(), "CSRF input not found");
            Matcher value = Pattern.compile("\\bvalue=\"([^\"]+)\"").matcher(input.group());
            assertTrue(value.find(), "CSRF token not found");
            String body = "username=" + encode(username) + "&password=" + encode(password) + "&_csrf=" + encode(value.group(1));
            HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri("/login"))
                    .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
            assertRedirect(response, "/dashboard");
        }
    }
}
