package com.netwatch.security.integration;

import com.jayway.jsonpath.JsonPath;
import com.netwatch.security.support.AuthenticatedApiTestSupport;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.netwatch.security.support.AuthenticatedApiTestSupport.given;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@Import(AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"netwatch.scheduler.enabled=false", "netwatch.security.bootstrap.enabled=false"})
class SessionRevocationIntegrationTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("netwatch_session_revoke_test")
            .withUsername("test").withPassword("test");

    private static final String PASSWORD = "NetWatch-Session-Test-2026!";
    private static final String NEW_PASSWORD = "NetWatch-Session-New-2026!";
    private static final String ME = "/api/auth/me";

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void shouldRevokeAllBrowserSessionsWhenDisabled() throws Exception {
        String username = "session-disable";
        long id = create(username, "ROLE_VIEWER");
        Browser first = login(username, PASSWORD);
        Browser second = login(username, PASSWORD);
        put(id, "/enabled", """
                {"enabled":false}
                """).then().statusCode(200);
        assertEquals(401, first.get(ME).statusCode());
        assertEquals(401, second.get(ME).statusCode());
    }

    @Test
    void shouldNotReviveOldSessionAfterReenable() throws Exception {
        String username = "session-reenable";
        long id = create(username, "ROLE_VIEWER");
        Browser old = login(username, PASSWORD);
        put(id, "/enabled", """
                {"enabled":false}
                """).then().statusCode(200);
        put(id, "/enabled", """
                {"enabled":true}
                """).then().statusCode(200);
        assertEquals(401, old.get(ME).statusCode());
        assertEquals(200, login(username, PASSWORD).get(ME).statusCode());
    }

    @Test
    void shouldRequireLoginAfterRoleChange() throws Exception {
        String username = "session-role";
        long id = create(username, "ROLE_ADMIN");
        Browser old = login(username, PASSWORD);
        assertEquals(200, old.get("/api/users").statusCode());
        put(id, "/roles", """
                {"role":"ROLE_VIEWER"}
                """).then().statusCode(200);
        assertEquals(401, old.get("/api/users").statusCode());
        Browser fresh = login(username, PASSWORD);
        List<String> roles = JsonPath.read(fresh.get(ME).body(), "$.roles");
        assertEquals(List.of("ROLE_VIEWER"), roles);
        assertEquals(403, fresh.get("/api/users").statusCode());
    }

    @Test
    void shouldRevokeSessionAfterPasswordChange() throws Exception {
        String username = "session-password";
        long id = create(username, "ROLE_VIEWER");
        Browser old = login(username, PASSWORD);
        put(id, "/password", """
                {"password":"%s"}
                """.formatted(NEW_PASSWORD)).then().statusCode(204);
        assertEquals(401, old.get(ME).statusCode());
        assertEquals("error", new Browser().submitLogin(username, PASSWORD).getQuery());
        assertEquals(200, login(username, NEW_PASSWORD).get(ME).statusCode());
    }

    @Test
    void shouldKeepSessionAfterProfileChange() throws Exception {
        String username = "session-profile";
        long id = create(username, "ROLE_VIEWER");
        Browser old = login(username, PASSWORD);
        put(id, "", """
                {"email":"session-profile-new@example.test","fullName":"Updated User"}
                """).then().statusCode(200);
        assertEquals(200, old.get(ME).statusCode());
    }

    @Test
    void shouldKeepSessionAfterRejectedChange() throws Exception {
        String username = "session-rejected";
        long id = create(username, "ROLE_VIEWER");
        Browser old = login(username, PASSWORD);
        put(id, "/roles", """
                {"role":"ROLE_UNKNOWN"}
                """).then().statusCode(400);
        assertEquals(200, old.get(ME).statusCode());
    }

    @Test
    void shouldNotRevokeAnotherUsersSession() throws Exception {
        long id = create("session-target", "ROLE_VIEWER");
        create("session-other", "ROLE_VIEWER");
        Browser other = login("session-other", PASSWORD);
        put(id, "/enabled", """
                {"enabled":false}
                """).then().statusCode(200);
        assertEquals(200, other.get(ME).statusCode());
    }

    @Test
    void shouldRedirectRevokedBrowserSessionToLogin() throws Exception {
        String username = "session-web";
        long id = create(username, "ROLE_ADMIN");
        Browser old = login(username, PASSWORD);
        assertEquals(200, old.get("/swagger-ui/index.html").statusCode());
        put(id, "/roles", """
                {"role":"ROLE_VIEWER"}
                """).then().statusCode(200);
        HttpResponse<String> response = old.get("/swagger-ui/index.html");
        assertEquals(302, response.statusCode());
        URI location = URI.create(response.headers().firstValue("Location").orElseThrow());
        assertEquals("/login", location.getPath());
        assertEquals("expired", location.getQuery());
        assertEquals(401, old.get(ME).statusCode());
    }

    private long create(String username, String role) {
        return given(port).contentType(ContentType.JSON).body("""
                {"username":"%s","email":"%s@example.test","password":"%s",
                 "fullName":"Session Test User","role":"%s"}
                """.formatted(username, username, PASSWORD, role))
                .post("/api/users").then().statusCode(201).extract().jsonPath().getLong("id");
    }

    private Response put(long id, String suffix, String json) {
        return given(port).contentType(ContentType.JSON).body(json).put("/api/users/" + id + suffix);
    }

    private Browser login(String username, String password) throws Exception {
        Browser browser = new Browser();
        URI redirect = browser.submitLogin(username, password);
        assertEquals("/dashboard", redirect.getPath());
        assertEquals(200, browser.get(ME).statusCode());
        return browser;
    }

    private final class Browser {
        private final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(10)).build();

        private HttpResponse<String> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(uri(path))
                    .timeout(Duration.ofSeconds(15)).GET().build(), HttpResponse.BodyHandlers.ofString());
        }

        private URI submitLogin(String username, String password) throws Exception {
            HttpResponse<String> page = get("/login");
            assertEquals(200, page.statusCode());
            Matcher input = Pattern.compile("<input\\b[^>]*\\bname=\"_csrf\"[^>]*>").matcher(page.body());
            assertTrue(input.find(), "CSRF input not found");
            Matcher token = Pattern.compile("\\bvalue=\"([^\"]+)\"").matcher(input.group());
            assertTrue(token.find(), "CSRF token not found");
            String form = "username=" + encode(username) + "&password=" + encode(password)
                    + "&_csrf=" + encode(token.group(1));
            HttpRequest request = HttpRequest.newBuilder(uri("/login"))
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(302, response.statusCode());
            return URI.create(response.headers().firstValue("Location").orElseThrow());
        }
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
