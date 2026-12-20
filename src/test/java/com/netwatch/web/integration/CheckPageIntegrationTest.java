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
class CheckPageIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("netwatch_check_page_test").withUsername("test").withPassword("test");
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
        assertRedirect(new Browser().get("/checks"), "/login");
    }

    @Test
    void shouldRenderAdminControls() throws Exception {
        Browser b = new Browser(); b.login(ADMIN, PASSWORD);
        HttpResponse<String> r = b.get("/checks");
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("id=\"add-check\""));
        assertTrue(r.body().contains("id=\"check-form\""));
        assertTrue(r.body().contains("id=\"severity-form\""));
        assertTrue(r.body().contains("data-can-delete=\"true\""));
        assertTrue(r.body().contains("/js/checks.js"));
        assertTrue(r.body().contains("/checks"));
    }

    @Test
    void shouldServeCheckAssets() throws Exception {
        Browser b = new Browser();
        assertEquals(200, b.get("/css/checks.css").statusCode());
        HttpResponse<String> js = b.get("/js/checks.js");
        assertEquals(200, js.statusCode(), js.body());
        assertTrue(js.body().contains("check-page"));
    }

    @Test
    void shouldAllowViewerOnlyRead() throws Exception {
        Browser admin = new Browser(); admin.login(ADMIN, PASSWORD);
        long device = createDevice(admin, "Check Viewer Fixture");
        Browser b = new Browser(); b.login(createUser("checks-viewer", "ROLE_VIEWER"), PASSWORD);
        HttpResponse<String> r = b.get("/checks");
        assertEquals(200, r.statusCode(), r.body());
        assertFalse(r.body().contains("id=\"add-check\""));
        assertFalse(r.body().contains("id=\"check-form\""));
        assertFalse(r.body().contains("id=\"severity-form\""));
        assertTrue(r.body().contains("data-can-edit=\"false\""));
        assertEquals(200, b.get("/api/checks").statusCode());
        assertEquals(403, b.mutate("/api/checks", "POST", payload(device,"Viewer Check",true)).statusCode());
    }

    @Test
    void shouldAllowOperatorEditButNotDelete() throws Exception {
        Browser b = new Browser(); b.login(createUser("checks-operator", "ROLE_OPERATOR"), PASSWORD);
        HttpResponse<String> r = b.get("/checks");
        assertEquals(200,r.statusCode(),r.body());
        assertTrue(r.body().contains("id=\"add-check\""));
        assertTrue(r.body().contains("data-can-delete=\"false\""));
        long device = createDevice(b,"Check Operator Fixture");
        HttpResponse<String> created = b.mutate("/api/checks","POST",payload(device,"Operator ICMP",true));
        assertEquals(201,created.statusCode(),created.body());
        Number id = com.jayway.jsonpath.JsonPath.read(created.body(),"$.id");
        String path = "/api/checks/" + id;
        assertEquals(200,b.mutate(path,"PUT",payload(device,"Operator Updated",false)).statusCode());
        assertEquals(403,b.mutate(path,"DELETE",null).statusCode());
    }

    @Test
    void shouldCreateUpdateAndDeleteThroughBrowserSession() throws Exception {
        Browser b = new Browser(); b.login(ADMIN,PASSWORD);
        long device = createDevice(b,"Check Admin Fixture");
        HttpResponse<String> created = b.mutate("/api/checks","POST",payload(device,"Admin ICMP",true));
        assertEquals(201,created.statusCode(),created.body());
        Number id = com.jayway.jsonpath.JsonPath.read(created.body(),"$.id");
        String path = "/api/checks/" + id;
        assertEquals(200,b.get(path).statusCode());
        HttpResponse<String> updated = b.mutate(path,"PUT",payload(device,"Admin Updated",false));
        assertEquals(200,updated.statusCode(),updated.body());
        assertFalse(com.jayway.jsonpath.JsonPath.<Boolean>read(updated.body(),"$.enabled"));
        assertEquals(204,b.mutate(path,"DELETE",null).statusCode());
        assertEquals(404,b.get(path).statusCode());
    }

    @Test
    void shouldUpdateSeverityThroughBrowserSession() throws Exception {
        Browser b = new Browser(); b.login(ADMIN,PASSWORD);
        long device = createDevice(b,"Check Severity Fixture");
        HttpResponse<String> created = b.mutate("/api/checks","POST",payload(device,"Severity ICMP",false));
        assertEquals(201,created.statusCode(),created.body());
        Number id = com.jayway.jsonpath.JsonPath.read(created.body(),"$.id");
        String path = "/api/checks/" + id + "/severity";
        HttpResponse<String> changed = b.mutate(path + "?severity=CRITICAL","PUT",null);
        assertEquals(204,changed.statusCode(),changed.body());
        HttpResponse<String> result = b.get(path);
        assertEquals(200,result.statusCode(),result.body());
        assertEquals("CRITICAL",com.jayway.jsonpath.JsonPath.<String>read(result.body(),"$.severity"));
    }

    private long createDevice(Browser b,String name) throws Exception {
        HttpResponse<String> response = b.mutate("/api/devices","POST", """
                {"name":"%s","host":"127.0.0.1","deviceType":"SERVER","enabled":true}
                """.formatted(name));
        assertEquals(201,response.statusCode(),response.body());
        Number id = com.jayway.jsonpath.JsonPath.read(response.body(),"$.id");
        return id.longValue();
    }

    private String payload(long device,String name,boolean enabled) {
        return """
                {"deviceId":%d,"name":"%s","checkType":"ICMP","intervalSeconds":60,"timeoutMs":5000,"failureThreshold":3,"enabled":%s}
                """.formatted(device,name,enabled);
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
