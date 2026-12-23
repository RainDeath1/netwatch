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
        properties = {"netwatch.scheduler.enabled=false", "netwatch.trigger.scheduler.enabled=false", "netwatch.security.bootstrap.enabled=false"})
class AlertPageIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("netwatch_alert_page_test").withUsername("test").withPassword("test");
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
        Browser b = new Browser();
        assertRedirect(b.get("/incidents"), "/login");
        assertRedirect(b.get("/triggers"), "/login");
    }

    @Test
    void shouldRenderAdminPages() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        HttpResponse<String> incidents = b.get("/incidents");
        assertEquals(200, incidents.statusCode(), incidents.body());
        assertTrue(incidents.body().contains("data-mode=\"incidents\""));
        assertTrue(incidents.body().contains("id=\"page-number\""));
        assertTrue(incidents.body().contains("id=\"incident-period\""));
        HttpResponse<String> triggers = b.get("/triggers");
        assertEquals(200, triggers.statusCode(), triggers.body());
        assertTrue(triggers.body().contains("id=\"add-trigger\""));
        assertTrue(triggers.body().contains("id=\"trigger-form\""));
        assertTrue(triggers.body().contains("/js/alerts.js"));
    }

    @Test
    void shouldServeAlertAssets() throws Exception {
        Browser b = new Browser();
        assertEquals(200, b.get("/css/alerts.css").statusCode());
        HttpResponse<String> js = b.get("/js/alerts.js");
        assertEquals(200, js.statusCode(), js.body());
        assertTrue(js.body().contains("alert-page"));
    }

    @Test
    void shouldAllowViewerReadOnly() throws Exception {
        Browser b = new Browser(); b.login(createUser("alerts-viewer", "ROLE_VIEWER"), PASSWORD);
        assertEquals(200, b.get("/incidents").statusCode());
        HttpResponse<String> r = b.get("/triggers");
        assertEquals(200, r.statusCode(), r.body());
        assertFalse(r.body().contains("id=\"add-trigger\""));
        assertFalse(r.body().contains("id=\"trigger-form\""));
        assertEquals(200, b.get("/api/incidents?limit=50&offset=0").statusCode());
        assertEquals(200, b.get("/api/triggers").statusCode());
        assertEquals(403, b.mutate("/api/triggers", "POST", payload(1, "Forbidden trigger", 60)).statusCode());
    }

    @Test
    void shouldReadIncidentWithFiltersAndDetails() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        long device = createDevice(b, "Alert Incident Fixture");
        HttpResponse<String> check = b.mutate("/api/checks", "POST", """
                {"deviceId":%d,"name":"Incident fixture TCP","checkType":"TCP","port":18081,"intervalSeconds":60,"timeoutMs":5000,"failureThreshold":3,"enabled":false}
                """.formatted(device));
        assertEquals(201, check.statusCode(), check.body());
        Number checkId = com.jayway.jsonpath.JsonPath.read(check.body(), "$.id");
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO incidents (check_id,title,description,severity,status,opened_at,resolved_at)
                VALUES (?, 'Alert page fixture', 'Test incident', 'CRITICAL', 'OPEN', CURRENT_TIMESTAMP, NULL)
                RETURNING id
                """, Long.class, checkId.longValue());
        HttpResponse<String> filtered = b.get("/api/incidents?deviceId="+device+"&status=OPEN&severity=CRITICAL&limit=50&offset=0");
        assertEquals(200, filtered.statusCode(), filtered.body());
        assertEquals(1, (Integer) com.jayway.jsonpath.JsonPath.read(filtered.body(), "$.length()"));
        HttpResponse<String> detail = b.get("/api/incidents/"+id);
        assertEquals(200, detail.statusCode(), detail.body());
        assertEquals("Alert page fixture", com.jayway.jsonpath.JsonPath.<String>read(detail.body(), "$.title"));
    }

    @Test
    void shouldAllowOperatorCreateAndUpdateTrigger() throws Exception {
        Browser b = new Browser(); b.login(createUser("alerts-operator", "ROLE_OPERATOR"), PASSWORD);
        HttpResponse<String> page = b.get("/triggers");
        assertEquals(200, page.statusCode(), page.body());
        assertTrue(page.body().contains("id=\"add-trigger\""));
        long device = createDevice(b, "Alert Operator Fixture");
        HttpResponse<String> created = b.mutate("/api/triggers", "POST", payload(device, "Operator uptime fixture", 60));
        assertEquals(201, created.statusCode(), created.body());
        Number id = com.jayway.jsonpath.JsonPath.read(created.body(), "$.id");
        String path = "/api/triggers/"+id;
        HttpResponse<String> updated = b.mutate(path, "PUT", payload(device, "Operator uptime updated", 50));
        assertTrue(updated.statusCode() >= 200 && updated.statusCode() < 300, updated.body());
        HttpResponse<String> result = b.get(path);
        assertEquals(200, result.statusCode(), result.body());
        assertEquals("Operator uptime updated", com.jayway.jsonpath.JsonPath.<String>read(result.body(), "$.name"));
        Number threshold = com.jayway.jsonpath.JsonPath.read(result.body(), "$.thresholdValue");
        assertEquals(50.0, threshold.doubleValue());
    }

    @Test
    void shouldChangeTriggerEnabledThroughBrowserSession() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        long device = createDevice(b, "Alert Toggle Fixture");
        HttpResponse<String> created = b.mutate("/api/triggers", "POST", payload(device, "Toggle uptime fixture", 60));
        assertEquals(201, created.statusCode(), created.body());
        Number id = com.jayway.jsonpath.JsonPath.read(created.body(), "$.id");
        String path = "/api/triggers/"+id;
        for (boolean enabled : new boolean[]{false,true}) {
            HttpResponse<String> changed = b.mutate(path+"/enabled?enabled="+enabled, "PUT", "{\"enabled\":"+enabled+"}");
            assertTrue(changed.statusCode() >= 200 && changed.statusCode() < 300, changed.body());
            HttpResponse<String> result = b.get(path);
            assertEquals(200, result.statusCode(), result.body());
            assertEquals(Boolean.valueOf(enabled), com.jayway.jsonpath.JsonPath.<Boolean>read(result.body(), "$.enabled"));
        }
    }

    @Test
    void historyFindsDeviceThroughMetricTriggerWithoutCheck() throws Exception {
        Browser browser = new Browser();
        browser.login(ADMIN, PASSWORD);
        long device = createDevice(browser, "Trigger history fixture");
        var created = browser.mutate("/api/triggers", "POST", payload(device, "History uptime", 60));
        assertEquals(201, created.statusCode(), created.body());
        Number trigger = com.jayway.jsonpath.JsonPath.read(created.body(), "$.id");
        jdbcTemplate.update("""
                INSERT INTO incidents(trigger_id, title, severity, status, opened_at, resolved_at)
                VALUES (?, 'History trigger', 'MAJOR', 'RESOLVED', now() - interval '1 minute', now())
                """, trigger.longValue());
        var result = browser.get("/api/incidents/history?deviceId=" + device);
        assertEquals(200, result.statusCode(), result.body());
        assertEquals("TRIGGER", com.jayway.jsonpath.JsonPath.<String>read(result.body(), "$.items[0].sourceType"));
        Number actual = com.jayway.jsonpath.JsonPath.read(result.body(), "$.items[0].deviceId");
        assertEquals(device, actual.longValue());
    }

    @Test
    void shouldFindIncidentOverlappingHistoricalPeriodAndPreserveDuration() throws Exception {
        Browser b=new Browser();b.login(ADMIN,PASSWORD);
        long device=createDevice(b,"Historical incident fixture");
        HttpResponse<String> check=b.mutate("/api/checks","POST","""
                {"deviceId":%d,"name":"History TCP","checkType":"TCP","port":18081,"intervalSeconds":60,"timeoutMs":5000,"failureThreshold":3,"enabled":false}
                """.formatted(device));
        assertEquals(201,check.statusCode(),check.body());
        Number checkId=com.jayway.jsonpath.JsonPath.read(check.body(),"$.id");
        jdbcTemplate.update("""
                INSERT INTO incidents(check_id,title,description,severity,status,opened_at,resolved_at)
                VALUES (?,'Overlaps history','Fixture','CRITICAL','RESOLVED','2026-09-30T00:00:00Z','2026-10-02T00:00:00Z'),
                       (?,'Too old','Fixture','CRITICAL','RESOLVED','2026-09-01T00:00:00Z','2026-09-02T00:00:00Z'),
                       (?,'Within history','Fixture','CRITICAL','RESOLVED','2026-11-01T00:00:00Z','2026-11-01T01:00:00Z')
                """,checkId.longValue(),checkId.longValue(),checkId.longValue());
        String root="/api/incidents/history?deviceId="+device+"&status=RESOLVED&severity=CRITICAL&from=2026-10-01T00:00:00Z&to=2026-12-01T00:00:00Z&limit=1";
        HttpResponse<String> first=b.get(root+"&offset=0");
        assertEquals(200,first.statusCode(),first.body());
        assertEquals("Within history",com.jayway.jsonpath.JsonPath.<String>read(first.body(),"$.items[0].title"));
        assertTrue(com.jayway.jsonpath.JsonPath.<Boolean>read(first.body(),"$.hasNext"));
        HttpResponse<String> second=b.get(root+"&offset=1");
        assertEquals(200,second.statusCode(),second.body());
        assertEquals("Overlaps history",com.jayway.jsonpath.JsonPath.<String>read(second.body(),"$.items[0].title"));
        Number duration=com.jayway.jsonpath.JsonPath.read(second.body(),"$.items[0].durationSeconds");
        assertEquals(172800,duration.longValue());
        assertFalse(com.jayway.jsonpath.JsonPath.<Boolean>read(second.body(),"$.hasNext"));
    }

    @Test
    void shouldProtectIncidentHistoryAndValidatePeriod() throws Exception {
        assertEquals(401,new Browser().get("/api/incidents/history").statusCode());
        Browser b=new Browser();b.login(createUser("incident-history-viewer","ROLE_VIEWER"),PASSWORD);
        assertEquals(200,b.get("/api/incidents/history?limit=1").statusCode());
        assertEquals(400,b.get("/api/incidents/history?from=2026-12-02T00:00:00Z&to=2026-12-01T00:00:00Z").statusCode());
        assertEquals(400,b.get("/api/incidents/history?limit=501").statusCode());
    }

    private long createDevice(Browser b, String name) throws Exception {
        HttpResponse<String> response = b.mutate("/api/devices", "POST", """
                {"name":"%s","host":"127.0.0.1","deviceType":"SERVER","enabled":true}
                """.formatted(name));
        assertEquals(201, response.statusCode(), response.body());
        Number id = com.jayway.jsonpath.JsonPath.read(response.body(), "$.id");
        return id.longValue();
    }

    private String payload(long device, String name, int threshold) {
        return """
                {"deviceId":%d,"interfaceId":null,"name":"%s","metricName":"system.agent.uptime","comparisonOperator":"LT","thresholdValue":%d,"recoveryValue":90,"severity":"MAJOR","requiredSamples":2,"recoverySamples":2,"enabled":true}
                """.formatted(device,name,threshold);
    }

    private String createUser(String name, String role) {
        Long id = jdbcTemplate.queryForObject("""
                INSERT INTO users (username, email, password_hash, full_name, enabled)
                VALUES (?, ?, ?, ?, TRUE) RETURNING id
                """, Long.class, name, name + "@example.test", passwordEncoder.encode(PASSWORD), name);
        jdbcTemplate.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = ?", id, role);
        return name;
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
        HttpResponse<String> mutate(String path, String method, String body) throws Exception {
            HttpResponse<String> csrf = get("/api/auth/csrf");
            assertEquals(200, csrf.statusCode(), csrf.body());
            String header = com.jayway.jsonpath.JsonPath.read(csrf.body(), "$.headerName");
            String token = com.jayway.jsonpath.JsonPath.read(csrf.body(), "$.token");
            return client.send(HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(15))
                    .header(header, token).header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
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
