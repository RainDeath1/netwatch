
package com.netwatch.security.integration;

import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.security.bootstrap.enabled=false"
        }
)
class SecurityApiIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_rbac_test")
                    .withUsername("test")
                    .withPassword("test");

    private static final String PASSWORD =
            "NetWatch-Test-2026!";

    @LocalServerPort
    private int port;


    @DynamicPropertySource
    static void configureProperties(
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

    @BeforeAll
    static void createUsers(
            @Autowired JdbcTemplate jdbcTemplate,
            @Autowired PasswordEncoder passwordEncoder) {

        createUser(jdbcTemplate, passwordEncoder,
                "rbac-admin", "ROLE_ADMIN", true);

        createUser(jdbcTemplate, passwordEncoder,
                "rbac-operator", "ROLE_OPERATOR", true);

        createUser(jdbcTemplate, passwordEncoder,
                "rbac-viewer", "ROLE_VIEWER", true);

        createUser(jdbcTemplate, passwordEncoder,
                "rbac-disabled", "ROLE_ADMIN", false);
    }

    @Test
    void shouldRejectAnonymousRequest() {

        given()
                .port(port)
                .when()
                .get("/api/devices")
                .then()
                .statusCode(401);
    }

    @Test
    void shouldRejectIncorrectPassword() {

        given()
                .port(port)
                .auth()
                .preemptive()
                .basic("rbac-admin", "wrong-password")
                .when()
                .get("/api/devices")
                .then()
                .statusCode(401);
    }

    @Test
    void shouldRejectDisabledUser() {

        authenticated("rbac-disabled")
                .when()
                .get("/api/devices")
                .then()
                .statusCode(401);
    }

    @Test
    void shouldReturnCurrentAdministrator() {

        authenticated("rbac-admin")
                .when()
                .get("/api/auth/me")
                .then()
                .statusCode(200)
                .body("username", equalTo("rbac-admin"))
                .body("roles", contains("ROLE_ADMIN"));
    }

    @Test
    void shouldAllowViewerToReadDevices() {

        authenticated("rbac-viewer")
                .when()
                .get("/api/devices")
                .then()
                .statusCode(200);
    }

    @Test
    void shouldAllowOperatorToReadDevices() {

        authenticated("rbac-operator")
                .when()
                .get("/api/devices")
                .then()
                .statusCode(200);
    }

    @Test
    void shouldAllowAdminToReadNotificationSettings() {

        authenticated("rbac-admin")
                .when()
                .get("/api/notifications/settings")
                .then()
                .statusCode(200);
    }

    @Test
    void shouldRejectOperatorAccessToNotificationSettings() {

        authenticated("rbac-operator")
                .when()
                .get("/api/notifications/settings")
                .then()
                .statusCode(403);
    }

    @Test
    void shouldRejectViewerAccessToNotificationHistory() {

        authenticated("rbac-viewer")
                .when()
                .get("/api/notifications/history")
                .then()
                .statusCode(403);
    }

    @Test
    void shouldAllowOperatorToReadNotificationHistory() {

        authenticated("rbac-operator")
                .when()
                .get("/api/notifications/history")
                .then()
                .statusCode(200);
    }

    @Test
    void shouldRejectPostWithoutCsrfToken() {

        authenticated("rbac-admin")
                .queryParam("sourceCheckId", 1)
                .queryParam("targetCheckId", 1)
                .queryParam("linkType", "FIBER")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(403);
    }

    @Test
    void shouldRejectInvalidCsrfToken() {

        Response csrf = getCsrf("rbac-admin");

        authenticated("rbac-admin")
                .cookie(
                        "JSESSIONID",
                        csrf.getCookie("JSESSIONID")
                )
                .header(
                        csrf.jsonPath().getString("headerName"),
                        "invalid-token"
                )
                .queryParam("sourceCheckId", 1)
                .queryParam("targetCheckId", 1)
                .queryParam("linkType", "FIBER")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(403);
    }

    @Test
    void shouldAllowOperatorToReachDiscoveryController() {

        authenticatedWithCsrf("rbac-operator")
                .queryParam("sourceCheckId", 1)
                .queryParam("targetCheckId", 1)
                .queryParam("linkType", "FIBER")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(400);
    }

    @Test
    void shouldRejectViewerDiscoveryEvenWithValidCsrf() {

        authenticatedWithCsrf("rbac-viewer")
                .queryParam("sourceCheckId", 1)
                .queryParam("targetCheckId", 1)
                .queryParam("linkType", "FIBER")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(403);
    }

    @Test
    void shouldRejectOperatorDeviceDeletion() {

        authenticatedWithCsrf("rbac-operator")
                .when()
                .delete("/api/devices/{id}", Long.MAX_VALUE)
                .then()
                .statusCode(403);
    }

    @Test
    void shouldAllowAdminToReachDiscoveryController() {

        authenticatedWithCsrf("rbac-admin")
                .queryParam("sourceCheckId", 1)
                .queryParam("targetCheckId", 1)
                .queryParam("linkType", "FIBER")
                .when()
                .post("/api/topology/discovery/lldp")
                .then()
                .statusCode(400);
    }

    private RequestSpecification authenticated(
            String username) {

        return given()
                .port(port)
                .auth()
                .preemptive()
                .basic(username, PASSWORD);
    }

    private Response getCsrf(String username) {

        Response response = authenticated(username)
                .when()
                .get("/api/auth/csrf")
                .then()
                .statusCode(200)
                .body("token", notNullValue())
                .body("headerName", notNullValue())
                .extract()
                .response();

        assertNotNull(
                response.getCookie("JSESSIONID")
        );

        return response;
    }

    private RequestSpecification authenticatedWithCsrf(
            String username) {

        Response csrf = getCsrf(username);

        return authenticated(username)
                .cookie(
                        "JSESSIONID",
                        csrf.getCookie("JSESSIONID")
                )
                .header(
                        csrf.jsonPath().getString("headerName"),
                        csrf.jsonPath().getString("token")
                );
    }

    private static void createUser(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            String username,
            String role,
            boolean enabled)  {

        Long userId = jdbcTemplate.queryForObject(
                """
                INSERT INTO users (
                    username,
                    email,
                    password_hash,
                    full_name,
                    enabled
                )
                VALUES (?, ?, ?, ?, ?)
                RETURNING id
                """,
                Long.class,
                username,
                username + "@example.test",
                passwordEncoder.encode(PASSWORD),
                username,
                enabled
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
                userId,
                role
        );
    }
}
