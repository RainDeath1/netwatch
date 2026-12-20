package com.netwatch.security.integration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.security.bootstrap.enabled=false"
        }
)
class LoginPageIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_login_page_test")
                    .withUsername("test")
                    .withPassword("test");

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void shouldRenderCustomLoginPageWithCsrf() {
        given().port(port)
                .when().get("/login")
                .then().statusCode(200)
                .contentType(containsString("text/html"))
                .body(containsString("NetWatch"))
                .body(containsString("name=\"username\""))
                .body(containsString("name=\"password\""))
                .body(containsString("name=\"_csrf\""))
                .body(containsString("/css/login.css"))
                .body(not(containsString("data-testid=\"login-error\"")))
                .body(not(containsString("data-testid=\"logout-success\"")));
    }

    @Test
    void shouldRenderLoginError() {
        given().port(port).queryParam("error", "true")
                .when().get("/login")
                .then().statusCode(200)
                .body(containsString("data-testid=\"login-error\""));
    }

    @Test
    void shouldRenderLogoutMessage() {
        given().port(port).queryParam("logout", "true")
                .when().get("/login")
                .then().statusCode(200)
                .body(containsString("data-testid=\"logout-success\""));
    }

    @Test
    void shouldServeLoginStylesWithoutAuthentication() {
        given().port(port)
                .when().get("/css/login.css")
                .then().statusCode(200)
                .contentType(containsString("text/css"))
                .body(containsString(".login-card"));
    }
}
