
package com.netwatch.security.integration;

import com.jayway.jsonpath.JsonPath;
import com.netwatch.security.support.AuthenticatedApiTestSupport;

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
class LoginLogoutIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_session_test")
                    .withUsername("test")
                    .withPassword("test");

    private static final String USERNAME =
            "netwatch-functional-test-admin";

    private static final String PASSWORD =
            "NetWatch-Functional-Test-2026!";

    @LocalServerPort
    private int port;

    private final CookieManager cookies =
            new CookieManager(
                    null,
                    CookiePolicy.ACCEPT_ALL
            );

    private final HttpClient client =
            HttpClient.newBuilder()
                    .cookieHandler(cookies)
                    .followRedirects(
                            HttpClient.Redirect.NEVER
                    )
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();

    @DynamicPropertySource
    static void configureDatabase(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.datasource.url",
                POSTGRES::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                POSTGRES::getUsername
        );

        registry.add(
                "spring.datasource.password",
                POSTGRES::getPassword
        );
    }

    @Test
    void shouldDisplayLoginPage() throws Exception {

        HttpResponse<String> response = get("/login");

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("username"));
        assertTrue(response.body().contains("password"));
        assertTrue(response.body().contains("_csrf"));
    }

    @Test
    void shouldLoginAndAccessProtectedApi()
            throws Exception {

        login();

        HttpResponse<String> response =
                get("/api/auth/me");

        assertEquals(200, response.statusCode());

        String username = JsonPath.read(
                response.body(),
                "$.username"
        );

        assertEquals(USERNAME, username);

        assertTrue(
                response.body().contains("ROLE_ADMIN")
        );
    }

    @Test
    void shouldRejectIncorrectPassword()
            throws Exception {

        String csrf = getLoginCsrf();

        HttpResponse<String> response = postForm(
                "/login",
                "username=" + encode(USERNAME)
                        + "&password=incorrect-password"
                        + "&_csrf=" + encode(csrf)
        );

        assertRedirect(response, "/login", "error");

        assertEquals(
                401,
                get("/api/auth/me").statusCode()
        );
    }

    @Test
    void shouldRejectLoginWithoutCsrf()
            throws Exception {

        HttpResponse<String> response = postForm(
                "/login",
                "username=" + encode(USERNAME)
                        + "&password=" + encode(PASSWORD)
        );

        assertEquals(403, response.statusCode());

        assertEquals(
                401,
                get("/api/auth/me").statusCode()
        );
    }

    @Test
    void shouldLogoutAndInvalidateSession()
            throws Exception {

        login();

        assertEquals(
                200,
                get("/api/auth/me").statusCode()
        );

        HttpResponse<String> csrfResponse =
                get("/api/auth/csrf");

        assertEquals(200, csrfResponse.statusCode());

        String token = JsonPath.read(
                csrfResponse.body(),
                "$.token"
        );

        String parameterName = JsonPath.read(
                csrfResponse.body(),
                "$.parameterName"
        );

        HttpResponse<String> logout = postForm(
                "/logout",
                encode(parameterName)
                        + "=" + encode(token)
        );

        assertRedirect(logout, "/login", "logout");

        assertEquals(
                401,
                get("/api/auth/me").statusCode()
        );
    }

    @Test
    void shouldRejectLogoutWithoutCsrf()
            throws Exception {

        login();

        HttpResponse<String> response =
                postForm("/logout", "");

        assertEquals(403, response.statusCode());

        assertEquals(
                200,
                get("/api/auth/me").statusCode()
        );
    }

    private void login() throws Exception {

        String csrf = getLoginCsrf();

        HttpResponse<String> response = postForm(
                "/login",
                "username=" + encode(USERNAME)
                        + "&password=" + encode(PASSWORD)
                        + "&_csrf=" + encode(csrf)
        );

        assertRedirect(response, "/dashboard", null);    }

    private String getLoginCsrf() throws Exception {

        HttpResponse<String> response = get("/login");

        assertEquals(200, response.statusCode());

        Matcher inputMatcher = Pattern.compile(
                "<input\\b[^>]*\\bname=\"_csrf\"[^>]*>"
        ).matcher(response.body());

        assertTrue(
                inputMatcher.find(),
                "CSRF input not found"
        );

        Matcher valueMatcher = Pattern.compile(
                "\\bvalue=\"([^\"]+)\""
        ).matcher(inputMatcher.group());

        assertTrue(
                valueMatcher.find(),
                "CSRF token not found"
        );

        return valueMatcher.group(1);
    }

    private HttpResponse<String> get(String path)
            throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri(path))
                .timeout(Duration.ofSeconds(15))
                .GET()
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );
    }

    private HttpResponse<String> postForm(
            String path,
            String body) throws Exception {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri(path))
                .timeout(Duration.ofSeconds(15))
                .header(
                        "Content-Type",
                        "application/x-www-form-urlencoded"
                )
                .POST(
                        HttpRequest.BodyPublishers.ofString(body)
                )
                .build();

        return client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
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

    private void assertRedirect(
            HttpResponse<String> response,
            String expectedPath,
            String expectedQuery) {

        assertEquals(
                302,
                response.statusCode(),
                response.body()
        );

        URI location = URI.create(
                response.headers()
                        .firstValue("Location")
                        .orElseThrow()
        );

        assertEquals(expectedPath, location.getPath());
        assertEquals(expectedQuery, location.getQuery());
    }
}
