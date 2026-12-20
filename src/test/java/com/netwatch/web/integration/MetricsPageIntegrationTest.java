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
class MetricsPageIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("netwatch_metrics_page_test").withUsername("test").withPassword("test");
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
        assertRedirect(new Browser().get("/metrics"), "/login");
    }
    @Test
    void shouldRenderAdminControls() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        HttpResponse<String> r = b.get("/metrics");
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("id=\"snmp-profile\""));
        assertTrue(r.body().contains("id=\"metric-period\""));
        assertTrue(r.body().contains("id=\"metric-zoom-in\""));
        assertTrue(r.body().contains("data-operation=\"interfaces/discover\""));
        assertTrue(r.body().contains("/js/metrics.js?v=172"));
        assertTrue(Pattern.compile("<a\\b(?=[^>]*href=\"/metrics\")(?=[^>]*aria-current=\"page\")[^>]*>")
                .matcher(r.body()).find(), "Metrics navigation link must be active");
        assertFalse(r.body().contains("Автоматический выбор / без параметра"));
        HttpResponse<String> dashboard = b.get("/dashboard");
        assertEquals(200, dashboard.statusCode(), dashboard.body());
        assertTrue(dashboard.body().contains("href=\"/metrics\""), "Metrics link must be available from dashboard");
    }
    @Test
    void shouldServeMetricAssets() throws Exception {
        Browser b = new Browser();
        assertEquals(200, b.get("/css/metrics.css").statusCode());
        HttpResponse<String> r = b.get("/js/metrics.js");
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("metric-plot"));
        assertTrue(r.body().contains("16.7.3"), "Outdated metrics.js resource");
    }
    @Test
    void shouldAllowViewerReadOnly() throws Exception {
        Browser b = new Browser(); b.login(createUser("metrics-viewer", "ROLE_VIEWER"), PASSWORD);
        HttpResponse<String> r = b.get("/metrics");
        assertEquals(200, r.statusCode(), r.body());
        assertFalse(r.body().contains("id=\"snmp-profile\""));
        assertFalse(r.body().contains("data-operation=\"interfaces/discover\""));
        assertEquals(403, b.mutate("/api/devices/1/interfaces/discover", "POST", null).statusCode());
    }
    @Test
    void shouldAllowOperatorCollectWithoutProfileManagement() throws Exception {
        Browser b = new Browser(); b.login(createUser("metrics-operator", "ROLE_OPERATOR"), PASSWORD);
        HttpResponse<String> r = b.get("/metrics");
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("data-operation=\"metrics/collect\""));
        assertFalse(r.body().contains("id=\"snmp-profile\""));
        assertEquals(403, b.get("/api/devices/1/snmp-profile").statusCode());
    }
    @Test
    void shouldManageSnmpProfileThroughSession() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        long id = createDevice(b, "Metrics Profile Fixture");
        String path = "/api/devices/" + id + "/snmp-profile";
        HttpResponse<String> r = b.mutate(path, "PUT", "{\"version\":\"V2C\",\"credentialKey\":\"LINUX\",\"enabled\":true}");
        assertEquals(200, r.statusCode(), r.body());
        assertEquals(200, b.get(path).statusCode());
        HttpResponse<String> interfaces = b.get("/api/devices/" + id + "/interfaces");
        assertEquals(200, interfaces.statusCode(), interfaces.body());
        assertEquals(0, (Integer) com.jayway.jsonpath.JsonPath.read(interfaces.body(), "$.length()"));
    }

    @Test
    void shouldAggregateTwoMonthsWithoutDroppingSamplesOrPeaks() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        long id = createDevice(b, "History metric fixture");
        jdbcTemplate.update("""
                INSERT INTO metrics(device_id,interface_id,metric_name,metric_value,unit,collected_at)
                SELECT ?,NULL,'history.test',CASE WHEN n=600 THEN 1000 ELSE 10 END,'bps',
                       TIMESTAMPTZ '2026-10-01 00:00:00+00' + n * INTERVAL '1 hour'
                FROM generate_series(0,1199) n
                """,id);
        String root="/api/devices/"+id+"/history/";
        HttpResponse<String> names=b.get(root+"metric-names");
        assertEquals(200,names.statusCode(),names.body());
        assertTrue(names.body().contains("history.test"));
        HttpResponse<String> r=b.get(root+"metrics?metricName=history.test&from=2026-10-01T00:00:00Z&to=2026-12-01T00:00:00Z");
        assertEquals(200,r.statusCode(),r.body());
        Number count=com.jayway.jsonpath.JsonPath.read(r.body(),"$.sampleCount");
        Number max=com.jayway.jsonpath.JsonPath.read(r.body(),"$.max");
        Number min=com.jayway.jsonpath.JsonPath.read(r.body(),"$.min");
        Number avg=com.jayway.jsonpath.JsonPath.read(r.body(),"$.average");
        assertEquals(1200,count.longValue());
        assertEquals(1000,max.intValue());
        assertEquals(10,min.intValue());
        assertEquals(10.825,avg.doubleValue(),0.00001);
        assertTrue((Integer)com.jayway.jsonpath.JsonPath.read(r.body(),"$.buckets.length()")<=600);
        HttpResponse<String> zoom=b.get(root+"metrics?metricName=history.test&from=2026-10-26T00:00:00Z&to=2026-10-26T02:00:00Z");
        assertEquals(200,zoom.statusCode(),zoom.body());
        Number detailCount=com.jayway.jsonpath.JsonPath.read(zoom.body(),"$.sampleCount");
        assertEquals(2,detailCount.intValue());
    }

    @Test
    void shouldRejectReversedRangeAndReturnEmptyHistory() throws Exception {
        Browser b = new Browser(); b.login(ADMIN,PASSWORD);
        long id=createDevice(b,"Empty history fixture");
        String root="/api/devices/"+id+"/history/metrics?metricName=absent";
        assertEquals(400,b.get(root+"&from=2026-12-02T00:00:00Z&to=2026-12-01T00:00:00Z").statusCode());
        HttpResponse<String> empty=b.get(root+"&from=2026-10-01T00:00:00Z&to=2026-12-01T00:00:00Z");
        assertEquals(200,empty.statusCode(),empty.body());
        Number count=com.jayway.jsonpath.JsonPath.read(empty.body(),"$.sampleCount");
        assertEquals(0,count.intValue());
        assertEquals(0,(Integer)com.jayway.jsonpath.JsonPath.read(empty.body(),"$.buckets.length()"));
    }

    @Test
    void shouldProtectHistoryAndPermitViewer() throws Exception {
        assertEquals(401,new Browser().get("/api/devices/1/history/metric-names").statusCode());
        Browser admin=new Browser();admin.login(ADMIN,PASSWORD);
        long id=createDevice(admin,"Viewer history fixture");
        Browser viewer=new Browser();viewer.login(createUser("metric-history-viewer","ROLE_VIEWER"),PASSWORD);
        assertEquals(200,viewer.get("/api/devices/"+id+"/history/metric-names").statusCode());
    }

    private long createDevice(Browser b, String name) throws Exception {
        HttpResponse<String> response = b.mutate("/api/devices", "POST", """
                {"name":"%s","host":"127.0.0.1","deviceType":"SERVER","enabled":true}
                """.formatted(name));
        assertEquals(201, response.statusCode(), response.body());
        Number id = com.jayway.jsonpath.JsonPath.read(response.body(), "$.id");
        return id.longValue();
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
