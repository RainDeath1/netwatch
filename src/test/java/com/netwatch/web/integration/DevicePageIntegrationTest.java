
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
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.security.bootstrap.enabled=false"
        }
)
class DevicePageIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_device_page_test")
                    .withUsername("test")
                    .withPassword("test");

    private static final String ADMIN =
            "netwatch-functional-test-admin";

    private static final String PASSWORD =
            "NetWatch-Functional-Test-2026!";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void configureDatabase(
            DynamicPropertyRegistry registry) {

        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void shouldRedirectAnonymousToLogin() throws Exception {

        assertRedirect(
                new Browser().get("/devices"),
                "/login"
        );
    }

    @Test
    void shouldRenderAdminControls() throws Exception {

        Browser b = new Browser();
        b.login(ADMIN, PASSWORD);

        HttpResponse<String> r = b.get("/devices");

        assertEquals(200, r.statusCode(), r.body());

        assertTrue(r.body().contains("id=\"add-device\""));
        assertTrue(r.body().contains("data-can-delete=\"true\""));
        assertTrue(r.body().contains("id=\"device-form\""));
        assertTrue(r.body().contains("/js/devices.js"));
        assertTrue(r.body().contains("/devices"));
    }

    @Test
    void shouldServeDeviceAssets() throws Exception {

        Browser b = new Browser();

        assertEquals(
                200,
                b.get("/css/devices.css").statusCode()
        );

        HttpResponse<String> js = b.get("/js/devices.js");

        assertEquals(200, js.statusCode(), js.body());
        assertTrue(js.body().contains("device-page"));
    }

    @Test
    void shouldAllowViewerOnlyRead() throws Exception {

        Browser b = new Browser();

        b.login(
                createUser("devices-viewer", "ROLE_VIEWER"),
                PASSWORD
        );

        HttpResponse<String> r = b.get("/devices");

        assertEquals(200, r.statusCode(), r.body());

        assertFalse(r.body().contains("id=\"add-device\""));
        assertFalse(r.body().contains("id=\"device-form\""));
        assertTrue(r.body().contains("data-can-edit=\"false\""));

        assertEquals(
                200,
                b.get("/api/devices").statusCode()
        );

        assertEquals(
                403,
                b.mutate(
                        "/api/devices",
                        "POST",
                        payload("Viewer Denied", true)
                ).statusCode()
        );
    }

    @Test
    void shouldAllowOperatorEditButNotDelete()
            throws Exception {

        Browser b = new Browser();

        b.login(
                createUser("devices-operator", "ROLE_OPERATOR"),
                PASSWORD
        );

        HttpResponse<String> r = b.get("/devices");

        assertEquals(200, r.statusCode(), r.body());

        assertTrue(r.body().contains("id=\"add-device\""));
        assertTrue(r.body().contains("data-can-delete=\"false\""));

        HttpResponse<String> created = b.mutate(
                "/api/devices",
                "POST",
                payload("Operator Device", true)
        );

        assertEquals(201, created.statusCode(), created.body());

        Number id = com.jayway.jsonpath.JsonPath.read(
                created.body(),
                "$.id"
        );

        assertEquals(
                200,
                b.mutate(
                        "/api/devices/" + id,
                        "PUT",
                        payload("Operator Updated", false)
                ).statusCode()
        );

        assertEquals(
                403,
                b.mutate(
                        "/api/devices/" + id,
                        "DELETE",
                        null
                ).statusCode()
        );
    }

    @Test
    void shouldCreateFilterUpdateAndDeleteThroughBrowserSession()
            throws Exception {

        Browser b = new Browser();
        b.login(ADMIN, PASSWORD);

        HttpResponse<String> created = b.mutate(
                "/api/devices",
                "POST",
                payload("Web Fixture Unique", true)
        );

        assertEquals(201, created.statusCode(), created.body());

        Number id = com.jayway.jsonpath.JsonPath.read(
                created.body(),
                "$.id"
        );

        String path = "/api/devices/" + id;

        HttpResponse<String> filtered = b.get(
                "/api/devices?name=Web%20Fixture%20Unique"
                        + "&deviceType=SERVER&enabled=true"
        );

        assertEquals(200, filtered.statusCode(), filtered.body());

        assertEquals(
                1,
                (Integer) com.jayway.jsonpath.JsonPath.read(
                        filtered.body(),
                        "$.length()"
                )
        );

        HttpResponse<String> updated = b.mutate(
                path,
                "PUT",
                payload("Web Fixture Updated", false)
        );

        assertEquals(200, updated.statusCode(), updated.body());

        assertEquals(
                "Rack A",
                com.jayway.jsonpath.JsonPath.<String>read(
                        updated.body(),
                        "$.location"
                )
        );

        assertEquals(
                "Web fixture description",
                com.jayway.jsonpath.JsonPath.<String>read(
                        updated.body(),
                        "$.description"
                )
        );

        assertFalse(
                com.jayway.jsonpath.JsonPath.<Boolean>read(
                        updated.body(),
                        "$.enabled"
                )
        );

        assertEquals(
                204,
                b.mutate(path, "DELETE", null).statusCode()
        );

        assertEquals(
                404,
                b.get(path).statusCode()
        );
    }

    private String payload(String name, boolean enabled) {

        return """
                {
                    "name": "%s",
                    "host": "127.0.0.1",
                    "deviceType": "SERVER",
                    "description": "Web fixture description",
                    "location": "Rack A",
                    "enabled": %s
                }
                """.formatted(name, enabled);
    }

    private String createUser(String name, String role) {

        Long id = jdbcTemplate.queryForObject(
                """
                INSERT INTO users (
                    username,
                    email,
                    password_hash,
                    full_name,
                    enabled
                )
                VALUES (?, ?, ?, ?, TRUE)
                RETURNING id
                """,
                Long.class,
                name,
                name + "@example.test",
                passwordEncoder.encode(PASSWORD),
                name
        );

        jdbcTemplate.update(
                """
                INSERT INTO user_roles (
                    user_id,
                    role_id
                )
                SELECT ?, id
                FROM roles
                WHERE name = ?
                """,
                id,
                role
        );

        return name;
    }

    private void assertRedirect(
            HttpResponse<String> response,
            String path) {

        assertEquals(
                302,
                response.statusCode(),
                response.body()
        );

        assertEquals(
                path,
                URI.create(
                        response.headers()
                                .firstValue("Location")
                                .orElseThrow()
                ).getPath()
        );
    }

    private URI uri(String path) {

        return URI.create(
                "http://127.0.0.1:" + port + path
        );
    }

    private String encode(String value) {

        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8
        );
    }

    private final class Browser {

        private final HttpClient client =
                HttpClient.newBuilder()
                        .cookieHandler(
                                new CookieManager(
                                        null,
                                        CookiePolicy.ACCEPT_ALL
                                )
                        )
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .connectTimeout(Duration.ofSeconds(10))
                        .build();

        HttpResponse<String> get(String path)
                throws Exception {

            return client.send(
                    HttpRequest.newBuilder(uri(path))
                            .timeout(Duration.ofSeconds(15))
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
        }

        HttpResponse<String> mutate(
                String path,
                String method,
                String body) throws Exception {

            HttpResponse<String> csrf =
                    get("/api/auth/csrf");

            assertEquals(
                    200,
                    csrf.statusCode(),
                    csrf.body()
            );

            String header =
                    com.jayway.jsonpath.JsonPath.read(
                            csrf.body(),
                            "$.headerName"
                    );

            String token =
                    com.jayway.jsonpath.JsonPath.read(
                            csrf.body(),
                            "$.token"
                    );

            return client.send(
                    HttpRequest.newBuilder(uri(path))
                            .timeout(Duration.ofSeconds(15))
                            .header(header, token)
                            .header("Content-Type", "application/json")
                            .method(
                                    method,
                                    body == null
                                            ? HttpRequest.BodyPublishers.noBody()
                                            : HttpRequest.BodyPublishers.ofString(body)
                            )
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );
        }

        void login(String username, String password)
                throws Exception {

            HttpResponse<String> page = get("/login");

            assertEquals(
                    200,
                    page.statusCode(),
                    page.body()
            );

            Matcher input = Pattern.compile(
                    "<input\\b[^>]*\\bname=\"_csrf\"[^>]*>"
            ).matcher(page.body());

            assertTrue(
                    input.find(),
                    "CSRF input not found"
            );

            Matcher value = Pattern.compile(
                    "\\bvalue=\"([^\"]+)\""
            ).matcher(input.group());

            assertTrue(
                    value.find(),
                    "CSRF token not found"
            );

            String body =
                    "username=" + encode(username)
                            + "&password=" + encode(password)
                            + "&_csrf=" + encode(value.group(1));

            HttpResponse<String> response = client.send(
                    HttpRequest.newBuilder(uri("/login"))
                            .timeout(Duration.ofSeconds(15))
                            .header(
                                    "Content-Type",
                                    "application/x-www-form-urlencoded"
                            )
                            .POST(
                                    HttpRequest.BodyPublishers.ofString(body)
                            )
                            .build(),
                    HttpResponse.BodyHandlers.ofString()
            );

            assertRedirect(response, "/dashboard");
        }
    }
}
