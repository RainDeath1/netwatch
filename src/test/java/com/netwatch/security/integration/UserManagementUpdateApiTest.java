package com.netwatch.security.integration;

import com.netwatch.security.support.AuthenticatedApiTestSupport;
import com.netwatch.security.user.UpdateUserEnabledRequest;
import com.netwatch.security.user.UserManagementService;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.netwatch.security.support.AuthenticatedApiTestSupport.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@Import(AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"netwatch.scheduler.enabled=false", "netwatch.security.bootstrap.enabled=false"})
class UserManagementUpdateApiTest {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17")
            .withDatabaseName("netwatch_user_update_test")
            .withUsername("test").withPassword("test");

    private static final String PASSWORD = "NetWatch-User-Test-2026!";
    private static final String NEW_PASSWORD = "NetWatch-New-Password-2026!";
    private static final String SUPPORT_ADMIN = "netwatch-functional-test-admin";
    private static final String USERS = "/api/users/";

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private UserManagementService service;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM users WHERE username LIKE 'um-update-%'");
    }

    @Test
    void shouldUpdateProfile() {
        long id = create("um-update-profile", "ROLE_VIEWER");
        put(id, "", """
                {"email":"updated@example.test","fullName":" Updated Name "}
                """).then().statusCode(200)
                .body("email", equalTo("updated@example.test"))
                .body("fullName", equalTo("Updated Name"))
                .body("username", equalTo("um-update-profile"))
                .body("roles", contains("ROLE_VIEWER"));
        given(port).get(USERS + id).then().statusCode(200)
                .body("email", equalTo("updated@example.test"));
    }

    @Test
    void shouldRejectDuplicateEmail() {
        create("um-update-existing", "ROLE_VIEWER");
        long id = create("um-update-duplicate", "ROLE_VIEWER");
        put(id, "", """
                {"email":"um-update-existing@example.test","fullName":"Changed"}
                """).then().statusCode(409);
        given(port).get(USERS + id).then().statusCode(200)
                .body("email", equalTo("um-update-duplicate@example.test"));
    }

    @Test
    void shouldRejectInvalidProfile() {
        long id = create("um-update-invalid-profile", "ROLE_VIEWER");
        put(id, "", """
                {"email":"invalid","fullName":"Test"}
                """).then().statusCode(400);
        put(id, "", """
                {"email":"valid@example.test","fullName":" "}
                """).then().statusCode(400);
    }

    @Test
    void shouldChangeRoleAndApplyItToNewAuthentication() {
        String username = "um-update-role";
        long id = create(username, "ROLE_VIEWER");
        put(id, "/roles", """
                {"role":"ROLE_OPERATOR"}
                """).then().statusCode(200).body("roles", contains("ROLE_OPERATOR"));
        authenticated(username, PASSWORD).then().statusCode(200)
                .body("roles", contains("ROLE_OPERATOR"));
    }

    @Test
    void shouldRejectUnknownRole() {
        long id = create("um-update-invalid-role", "ROLE_VIEWER");
        put(id, "/roles", """
                {"role":"ROLE_UNKNOWN"}
                """).then().statusCode(400);
        given(port).get(USERS + id).then().statusCode(200)
                .body("roles", contains("ROLE_VIEWER"));
    }

    @Test
    void shouldDisableAndEnableUser() {
        String username = "um-update-enabled";
        long id = create(username, "ROLE_VIEWER");
        authenticated(username, PASSWORD).then().statusCode(200);
        put(id, "/enabled", """
                {"enabled":false}
                """).then().statusCode(200).body("enabled", equalTo(false));
        authenticated(username, PASSWORD).then().statusCode(401);
        put(id, "/enabled", """
                {"enabled":true}
                """).then().statusCode(200).body("enabled", equalTo(true));
        authenticated(username, PASSWORD).then().statusCode(200);
    }

    @Test
    void shouldRejectMissingEnabledFlag() {
        long id = create("um-update-invalid-enabled", "ROLE_VIEWER");
        put(id, "/enabled", "{}").then().statusCode(400);
    }

    @Test
    void shouldRejectDisablingLastActiveAdmin() {
        long id = supportAdminId();
        put(id, "/enabled", """
                {"enabled":false}
                """).then().statusCode(409);
        given(port).get(USERS + id).then().statusCode(200)
                .body("enabled", equalTo(true));
    }

    @Test
    void shouldRejectDemotingLastActiveAdmin() {
        long id = supportAdminId();
        put(id, "/roles", """
                {"role":"ROLE_VIEWER"}
                """).then().statusCode(409);
        given(port).get(USERS + id).then().statusCode(200)
                .body("roles", contains("ROLE_ADMIN"));
    }

    @Test
    void shouldAllowDisablingAnotherAdmin() {
        long id = create("um-update-other-admin", "ROLE_ADMIN");
        put(id, "/enabled", """
                {"enabled":false}
                """).then().statusCode(200).body("enabled", equalTo(false));
        authenticated("um-update-other-admin", PASSWORD).then().statusCode(401);
        assertEquals(1L, activeAdminCount());
    }

    @Test
    void shouldAllowDemotingAnotherAdmin() {
        long id = create("um-update-demote-admin", "ROLE_ADMIN");
        put(id, "/roles", """
                {"role":"ROLE_OPERATOR"}
                """).then().statusCode(200).body("roles", contains("ROLE_OPERATOR"));
        assertEquals(1L, activeAdminCount());
    }

    @Test
    void shouldNotCountDisabledAdminAsActive() {
        long other = create("um-update-disabled-admin", "ROLE_ADMIN");
        put(other, "/enabled", "{\"enabled\":false}").then().statusCode(200);
        put(supportAdminId(), "/roles", "{\"role\":\"ROLE_VIEWER\"}")
                .then().statusCode(409);
    }

    @Test
    void shouldChangePasswordAndRejectOldPassword() {
        String username = "um-update-password";
        long id = create(username, "ROLE_VIEWER");
        put(id, "/password", "{\"password\":\"" + NEW_PASSWORD + "\"}")
                .then().statusCode(204);
        authenticated(username, PASSWORD).then().statusCode(401);
        authenticated(username, NEW_PASSWORD).then().statusCode(200);
        String hash = jdbcTemplate.queryForObject("SELECT password_hash FROM users WHERE id = ?",
                String.class, id);
        assertNotNull(hash);
        assertNotEquals(NEW_PASSWORD, hash);
        assertTrue(passwordEncoder.matches(NEW_PASSWORD, hash));
    }

    @Test
    void shouldRejectShortAndOverlongPassword() {
        long id = create("um-update-invalid-password", "ROLE_VIEWER");
        put(id, "/password", "{\"password\":\"123\"}").then().statusCode(400);
        put(id, "/password", "{\"password\":\"" + "a".repeat(73) + "\"}")
                .then().statusCode(400);
        authenticated("um-update-invalid-password", PASSWORD).then().statusCode(200);
    }

    @Test
    void shouldReturn404ForMissingUser() {
        long id = Long.MAX_VALUE;
        put(id, "", "{\"email\":\"valid@example.test\",\"fullName\":\"Test\"}")
                .then().statusCode(404);
        put(id, "/roles", "{\"role\":\"ROLE_VIEWER\"}").then().statusCode(404);
        put(id, "/enabled", "{\"enabled\":false}").then().statusCode(404);
        put(id, "/password", "{\"password\":\"" + NEW_PASSWORD + "\"}").then().statusCode(404);
    }

    @Test
    void shouldRejectViewerMutationEvenWithValidCsrf() {
        String viewer = "um-update-viewer";
        long id = create(viewer, "ROLE_VIEWER");
        Response csrf = RestAssured.given().port(port).auth().preemptive().basic(viewer, PASSWORD)
                .get("/api/auth/csrf").then().statusCode(200).extract().response();
        assertNotNull(csrf.getCookie("JSESSIONID"));
        RestAssured.given().port(port).auth().preemptive().basic(viewer, PASSWORD)
                .cookie("JSESSIONID", csrf.getCookie("JSESSIONID"))
                .header(csrf.jsonPath().getString("headerName"), csrf.jsonPath().getString("token"))
                .contentType(ContentType.JSON).body("{\"role\":\"ROLE_ADMIN\"}")
                .put(USERS + id + "/roles").then().statusCode(403);
    }

    @Test
    void shouldKeepOneActiveAdminDuringConcurrentDisableRequests() throws Exception {
        long first = supportAdminId();
        long second = create("um-update-concurrent-admin", "ROLE_ADMIN");
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResult = executor.submit(() -> disableConcurrently(first, ready, start));
            var secondResult = executor.submit(() -> disableConcurrently(second, ready, start));
            try {
                assertTrue(ready.await(10, TimeUnit.SECONDS));
                start.countDown();
                List<Integer> results = List.of(firstResult.get(20, TimeUnit.SECONDS),
                        secondResult.get(20, TimeUnit.SECONDS));
                assertTrue(results.contains(200));
                assertTrue(results.contains(409));
                assertEquals(1L, activeAdminCount());
            } finally {
                start.countDown();
            }
        } finally {
            // Restore the shared test identity even if one assertion failed.
            jdbcTemplate.update("UPDATE users SET enabled = TRUE WHERE id = ?", first);
        }
    }

    private int disableConcurrently(long id, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Start timeout");
        try {
            service.updateEnabled(id, new UpdateUserEnabledRequest(false));
            return 200;
        } catch (ResponseStatusException ex) {
            return ex.getStatusCode().value();
        }
    }

    private long activeAdminCount() {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM users u
                JOIN user_roles ur ON ur.user_id = u.id
                JOIN roles r ON r.id = ur.role_id
                WHERE u.enabled = TRUE AND r.name = 'ROLE_ADMIN'
                """, Long.class);
    }

    private long supportAdminId() {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, SUPPORT_ADMIN);
    }

    private Response authenticated(String username, String password) {
        return RestAssured.given().port(port).auth().preemptive().basic(username, password).get("/api/auth/me");
    }

    private Response put(long id, String suffix, String json) {
        return given(port).contentType(ContentType.JSON).body(json).put(USERS + id + suffix);
    }

    private long create(String username, String role) {
        return given(port).contentType(ContentType.JSON).body("""
                {"username":"%s","email":"%s@example.test","password":"%s","fullName":"Test User","role":"%s"}
                """.formatted(username, username, PASSWORD, role))
                .post("/api/users").then().statusCode(201).extract().jsonPath().getLong("id");
    }
}
