
package com.netwatch.notification.controller;

import io.restassured.http.ContentType;
import io.restassured.response.Response;

import org.junit.jupiter.api.Test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@org.springframework.context.annotation.Import(com.netwatch.security.support.AuthenticatedApiTestSupport.TestUsersConfiguration.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "netwatch.scheduler.enabled=false",
                "netwatch.metrics.scheduler.enabled=false",
                "netwatch.discovery.scheduler.enabled=false",
                "netwatch.system-metrics.scheduler.enabled=false",
                "netwatch.trigger.scheduler.enabled=false",
                "netwatch.notification.scheduler.enabled=false"
        }
)
@Testcontainers
class NotificationSettingApiTest {

    private static final String BASE_URL =
            "/api/notifications/settings";

    @Container
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17")
                    .withDatabaseName("netwatch_notification_api_test")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void configureDatabase(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.datasource.url",
                postgres::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                postgres::getUsername
        );

        registry.add(
                "spring.datasource.password",
                postgres::getPassword
        );
    }

    @LocalServerPort
    private int port;

    @Test
    void shouldCreateEmailSetting() {

        createSetting(emailRequest())

                .then()
                .statusCode(201)
                .body("id", notNullValue())
                .body("name", equalTo("NOC Email"))
                .body("channel", equalTo("EMAIL"))
                .body("recipient",
                        equalTo("noc@example.test"))
                .body("minSeverity", equalTo("MAJOR"))
                .body("enabled", equalTo(true))
                .body("notifyOnRecovery", equalTo(true))
                .body("createdAt", notNullValue());
    }

    @Test
    void shouldCreateTelegramGroupSetting() {

        createSetting(
                telegramRequest("-1001234567890")
        )

                .then()
                .statusCode(201)
                .body("channel", equalTo("TELEGRAM"))
                .body("recipient",
                        equalTo("-1001234567890"))
                .body("minSeverity", equalTo("MAJOR"))
                .body("enabled", equalTo(true));
    }

    @Test
    void shouldCreateTelegramPrivateChatSetting() {

        createSetting(
                telegramRequest("123456789")
        )

                .then()
                .statusCode(201)
                .body("channel", equalTo("TELEGRAM"))
                .body("recipient", equalTo("123456789"));
    }

    @Test
    void shouldFindSettingById() {

        Long id = createAndGetId(emailRequest());

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL + "/" + id)

                .then()
                .statusCode(200)
                .body("name", equalTo("NOC Email"))
                .body("channel", equalTo("EMAIL"))
                .body("recipient",
                        equalTo("noc@example.test"));
    }

    @Test
    void shouldFilterAndPaginateSettings() {

        Long enabledId =
                createAndGetId(emailRequest());

        Map<String, Object> disabled = emailRequest();

        disabled.put("enabled", false);

        Long disabledId = createAndGetId(disabled);

        List<Long> enabledIds = com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("enabled", true)
                .queryParam("limit", 500)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getList("id", Long.class);

        assertTrue(enabledIds.contains(enabledId));
        assertFalse(enabledIds.contains(disabledId));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("enabled", false)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("enabled", everyItem(equalTo(false)));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("limit", 1)
                .queryParam("offset", 0)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(200)
                .body("size()", equalTo(1));
    }

    @Test
    void shouldUpdateSetting() {

        Long id = createAndGetId(emailRequest());

        Map<String, Object> body = emailRequest();

        body.put("name", "Critical NOC Alerts");
        body.put("minSeverity", "CRITICAL");
        body.put("notifyOnRecovery", false);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(body)

                .when()
                .put(BASE_URL + "/" + id)

                .then()
                .statusCode(200)
                .body("name",
                        equalTo("Critical NOC Alerts"))
                .body("minSeverity", equalTo("CRITICAL"))
                .body("notifyOnRecovery", equalTo(false))
                .body("channel", equalTo("EMAIL"))
                .body("recipient",
                        equalTo("noc@example.test"));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL + "/" + id)

                .then()
                .statusCode(200)
                .body("minSeverity", equalTo("CRITICAL"))
                .body("notifyOnRecovery", equalTo(false));
    }

    @Test
    void shouldDisableAndEnableSetting() {

        Long id = createAndGetId(emailRequest());

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("enabled", false)

                .when()
                .put(BASE_URL + "/" + id + "/enabled")

                .then()
                .statusCode(200)
                .body("enabled", equalTo(false));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL + "/" + id)

                .then()
                .statusCode(200)
                .body("enabled", equalTo(false));

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("enabled", true)

                .when()
                .put(BASE_URL + "/" + id + "/enabled")

                .then()
                .statusCode(200)
                .body("enabled", equalTo(true));
    }

    @Test
    void shouldRejectInvalidEmail() {

        for (String recipient : List.of(
                "invalid-email",
                "first@example.test,second@example.test",
                "Engineer <noc@example.test>"
        )) {

            Map<String, Object> body = emailRequest();

            body.put("recipient", recipient);

            createSetting(body)
                    .then()
                    .statusCode(400);
        }
    }

    @Test
    void shouldRejectInvalidTelegramChatId() {

        for (String recipient : List.of(
                "invalid-chat",
                "0",
                "@netwatch_channel",
                "9999999999999999999"
        )) {

            createSetting(
                    telegramRequest(recipient)
            )

                    .then()
                    .statusCode(400);
        }
    }

    @Test
    void shouldRejectMissingRequiredFields() {

        Map<String, Object> body = emailRequest();

        body.remove("channel");

        createSetting(body)
                .then()
                .statusCode(400);

        body = emailRequest();

        body.remove("enabled");

        createSetting(body)
                .then()
                .statusCode(400);
    }

    @Test
    void shouldRejectChangingChannel() {

        Long id = createAndGetId(emailRequest());

        Map<String, Object> body =
                telegramRequest("123456789");

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(body)

                .when()
                .put(BASE_URL + "/" + id)

                .then()
                .statusCode(400);
    }

    @Test
    void shouldRejectChangingRecipient() {

        Long id = createAndGetId(emailRequest());

        Map<String, Object> body = emailRequest();

        body.put(
                "recipient",
                "another@example.test"
        );

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(body)

                .when()
                .put(BASE_URL + "/" + id)

                .then()
                .statusCode(400);
    }

    @Test
    void shouldReturnNotFoundForMissingSetting() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)

                .when()
                .get(BASE_URL + "/999999999")

                .then()
                .statusCode(404);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("enabled", false)

                .when()
                .put(BASE_URL + "/999999999/enabled")

                .then()
                .statusCode(404);
    }

    @Test
    void shouldRejectInvalidPagination() {

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("limit", 0)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(400);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("limit", 501)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(400);

        com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .queryParam("offset", -1)

                .when()
                .get(BASE_URL)

                .then()
                .statusCode(400);
    }

    private Map<String, Object> emailRequest() {

        Map<String, Object> body =
                new LinkedHashMap<>();

        body.put("name", "NOC Email");
        body.put("channel", "EMAIL");
        body.put("recipient", "noc@example.test");
        body.put("minSeverity", "MAJOR");
        body.put("enabled", true);
        body.put("notifyOnRecovery", true);

        return body;
    }

    private Map<String, Object> telegramRequest(
            String recipient) {

        Map<String, Object> body = emailRequest();

        body.put("name", "NOC Telegram");
        body.put("channel", "TELEGRAM");
        body.put("recipient", recipient);

        return body;
    }

    private Response createSetting(
            Map<String, Object> body) {

        return com.netwatch.security.support.AuthenticatedApiTestSupport.given(port)
                .port(port)
                .contentType(ContentType.JSON)
                .body(body)

                .when()
                .post(BASE_URL);
    }

    private Long createAndGetId(
            Map<String, Object> body) {

        return createSetting(body)

                .then()
                .statusCode(201)
                .extract()
                .jsonPath()
                .getLong("id");
    }
}
