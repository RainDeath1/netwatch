
package com.netwatch.security.support;

import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Set;

public final class AuthenticatedApiTestSupport {

    private static final String USERNAME =
            "netwatch-functional-test-admin";

    private static final String PASSWORD =
            "NetWatch-Functional-Test-2026!";

    private static final Set<String> SAFE_METHODS =
            Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    private AuthenticatedApiTestSupport() {
    }

    public static RequestSpecification given(int port) {

        return RestAssured.given()
                .port(port)
                .auth()
                .preemptive()
                .basic(USERNAME, PASSWORD)

                .filter((request, response, context) -> {

                    if (!SAFE_METHODS.contains(
                            request.getMethod())) {

                        Response csrf = RestAssured.given()
                                .port(port)
                                .auth()
                                .preemptive()
                                .basic(USERNAME, PASSWORD)
                                .when()
                                .get("/api/auth/csrf")
                                .then()
                                .statusCode(200)
                                .extract()
                                .response();

                        request.cookie(
                                "JSESSIONID",
                                csrf.getCookie("JSESSIONID")
                        );

                        request.header(
                                csrf.jsonPath()
                                        .getString("headerName"),

                                csrf.jsonPath()
                                        .getString("token")
                        );
                    }

                    return context.next(request, response);
                });
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class TestUsersConfiguration {

        @Bean
        public ApplicationRunner functionalTestAdmin(
                JdbcTemplate jdbcTemplate,
                PasswordEncoder passwordEncoder) {

            return args -> {

                jdbcTemplate.update(
                        """
                        INSERT INTO users (
                            username,
                            email,
                            password_hash,
                            full_name,
                            enabled
                        )
                        VALUES (?, ?, ?, ?, TRUE)
                        ON CONFLICT (username) DO NOTHING
                        """,
                        USERNAME,
                        USERNAME + "@example.test",
                        passwordEncoder.encode(PASSWORD),
                        "Functional Test Administrator"
                );

                jdbcTemplate.update(
                        """
                        INSERT INTO user_roles (
                            user_id,
                            role_id
                        )
                        SELECT u.id, r.id
                        FROM users u
                        CROSS JOIN roles r
                        WHERE u.username = ?
                          AND r.name = 'ROLE_ADMIN'
                        ON CONFLICT DO NOTHING
                        """,
                        USERNAME
                );
            };
        }
    }
}
