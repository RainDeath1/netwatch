
package com.netwatch.security.integration;

import com.netwatch.security.support.AuthenticatedApiTestSupport;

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

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.Map;

import static com.netwatch.security.support.AuthenticatedApiTestSupport.given;
import static org.hamcrest.Matchers.*;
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
class UserManagementApiTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_users_test")
                    .withUsername("test")
                    .withPassword("test");

    private static final String PASSWORD =
            "NetWatch-User-Test-2026!";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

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

    @BeforeEach
    void cleanDatabase() {

        jdbcTemplate.update(
                """
                DELETE FROM users
                WHERE username LIKE 'um-api-%'
                """
        );
    }

    @Test
    void shouldCreateUser() {

        given(port)
                .contentType(ContentType.JSON)
                .body(userJson(
                        "um-api-operator",
                        "operator@example.test",
                        PASSWORD,
                        "ROLE_OPERATOR"
                ))
                .when()
                .post("/api/users")
                .then()
                .statusCode(201)
                .header(
                        "Location",
                        startsWith("/api/users/")
                )
                .body("id", notNullValue())
                .body(
                        "username",
                        equalTo("um-api-operator")
                )
                .body("enabled", equalTo(true))
                .body(
                        "roles",
                        contains("ROLE_OPERATOR")
                );
    }

    @Test
    void shouldStoreEncodedPassword() {

        createUser("um-api-password", "ROLE_VIEWER");

        String hash = jdbcTemplate.queryForObject(
                """
                SELECT password_hash
                FROM users
                WHERE username = ?
                """,
                String.class,
                "um-api-password"
        );

        assertNotNull(hash);
        assertNotEquals(PASSWORD, hash);
        assertTrue(passwordEncoder.matches(PASSWORD, hash));
    }

    @Test
    void shouldReturnAllUsers() {

        createUser("um-api-list-one", "ROLE_VIEWER");
        createUser("um-api-list-two", "ROLE_OPERATOR");

        given(port)
                .when()
                .get("/api/users")
                .then()
                .statusCode(200)
                .body(
                        "username",
                        hasItems(
                                "um-api-list-one",
                                "um-api-list-two"
                        )
                );
    }

    @Test
    void shouldReturnUserById() {

        long id = createUser(
                "um-api-by-id",
                "ROLE_VIEWER"
        );

        given(port)
                .when()
                .get("/api/users/{id}", id)
                .then()
                .statusCode(200)
                .body(
                        "username",
                        equalTo("um-api-by-id")
                )
                .body(
                        "roles",
                        contains("ROLE_VIEWER")
                );
    }

    @Test
    void shouldNotExposePassword() {

        long id = createUser(
                "um-api-secret",
                "ROLE_VIEWER"
        );

        Response response = given(port)
                .when()
                .get("/api/users/{id}", id)
                .then()
                .statusCode(200)
                .extract()
                .response();

        Map<String, Object> body =
                response.jsonPath().getMap("$");

        assertFalse(body.containsKey("password"));
        assertFalse(body.containsKey("passwordHash"));
        assertFalse(body.containsKey("password_hash"));
    }

    @Test
    void shouldRejectDuplicateUsername() {

        createUser("um-api-duplicate", "ROLE_VIEWER");

        given(port)
                .contentType(ContentType.JSON)
                .body(userJson(
                        "um-api-duplicate",
                        "another@example.test",
                        PASSWORD,
                        "ROLE_OPERATOR"
                ))
                .when()
                .post("/api/users")
                .then()
                .statusCode(409);
    }

    @Test
    void shouldRejectDuplicateEmail() {

        createUser("um-api-email", "ROLE_VIEWER");

        given(port)
                .contentType(ContentType.JSON)
                .body(userJson(
                        "um-api-email-second",
                        "um-api-email@example.test",
                        PASSWORD,
                        "ROLE_VIEWER"
                ))
                .when()
                .post("/api/users")
                .then()
                .statusCode(409);
    }

    @Test
    void shouldRejectInvalidRole() {

        given(port)
                .contentType(ContentType.JSON)
                .body(userJson(
                        "um-api-invalid-role",
                        "invalid-role@example.test",
                        PASSWORD,
                        "ROLE_UNKNOWN"
                ))
                .when()
                .post("/api/users")
                .then()
                .statusCode(400);
    }

    @Test
    void shouldRejectShortPassword() {

        given(port)
                .contentType(ContentType.JSON)
                .body(userJson(
                        "um-api-short-password",
                        "short@example.test",
                        "123",
                        "ROLE_VIEWER"
                ))
                .when()
                .post("/api/users")
                .then()
                .statusCode(400);
    }

    @Test
    void shouldReturnNotFound() {

        given(port)
                .when()
                .get("/api/users/{id}", Long.MAX_VALUE)
                .then()
                .statusCode(404);
    }

    @Test
    void shouldRejectAnonymousUser() {

        RestAssured.given()
                .port(port)
                .when()
                .get("/api/users")
                .then()
                .statusCode(401);
    }

    @Test
    void shouldRejectViewerAccess() {

        createUser(
                "um-api-viewer",
                "ROLE_VIEWER"
        );

        RestAssured.given()
                .port(port)
                .auth()
                .preemptive()
                .basic("um-api-viewer", PASSWORD)
                .when()
                .get("/api/users")
                .then()
                .statusCode(403);
    }

    @Test
    void shouldRejectOperatorAccess() {

        createUser(
                "um-api-operator-access",
                "ROLE_OPERATOR"
        );

        RestAssured.given()
                .port(port)
                .auth()
                .preemptive()
                .basic("um-api-operator-access", PASSWORD)
                .when()
                .get("/api/users")
                .then()
                .statusCode(403);
    }

    private long createUser(
            String username,
            String role) {

        return given(port)
                .contentType(ContentType.JSON)
                .body(userJson(
                        username,
                        username + "@example.test",
                        PASSWORD,
                        role
                ))
                .when()
                .post("/api/users")
                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
    }

    private String userJson(
            String username,
            String email,
            String password,
            String role) {

        return """
                {
                    "username": "%s",
                    "email": "%s",
                    "password": "%s",
                    "fullName": "Test User",
                    "role": "%s"
                }
                """.formatted(
                username,
                email,
                password,
                role
        );
    }
}
