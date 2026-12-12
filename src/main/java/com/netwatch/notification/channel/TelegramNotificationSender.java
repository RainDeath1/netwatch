
package com.netwatch.notification.channel;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;

import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

import java.net.URI;
import java.net.URLEncoder;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.charset.StandardCharsets;

import java.time.Duration;

@Component
public class TelegramNotificationSender
        implements NotificationSender {

    private static final String API_URL =
            "https://api.telegram.org/bot";

    private static final int MAX_MESSAGE_LENGTH =
            4096;

    private final String botToken;

    private final HttpClient httpClient;

    private final JsonMapper jsonMapper;

    @Autowired
    public TelegramNotificationSender(

            @Value("${netwatch.notification.telegram.bot-token:${NETWATCH_NOTIFICATION_TELEGRAM_BOT_TOKEN:}}")
            String botToken) {

        this(
                botToken,

                HttpClient.newBuilder()
                        .connectTimeout(
                                Duration.ofSeconds(5)
                        )
                        .followRedirects(
                                HttpClient.Redirect.NEVER
                        )
                        .build()
        );
    }

    TelegramNotificationSender(
            String botToken,
            HttpClient httpClient) {

        this.botToken = botToken.trim();

        this.httpClient = httpClient;

        this.jsonMapper =
                JsonMapper.builder().build();
    }

    @Override
    public NotificationChannel channel() {

        return NotificationChannel.TELEGRAM;
    }

    @Override
    public void send(NotificationJob job) {

        if (job.channel() != channel()) {

            throw new NotificationDeliveryException(
                    "Invalid notification channel"
            );
        }

        if (!botToken.matches(
                "[0-9]+:[A-Za-z0-9_-]+")) {

            throw new NotificationDeliveryException(
                    "Telegram bot token is missing or invalid"
            );
        }

        if (job.message() == null
                || job.message().isBlank()) {

            throw new NotificationDeliveryException(
                    "Telegram message is empty"
            );
        }

        String text = limitMessage(
                job.message()
        );

        String body =
                "chat_id=" + encode(job.recipient())
                        + "&text=" + encode(text);

        HttpRequest request = HttpRequest.newBuilder()

                .uri(
                        URI.create(
                                API_URL
                                        + botToken
                                        + "/sendMessage"
                        )
                )

                .timeout(
                        Duration.ofSeconds(15)
                )

                .header(
                        "Content-Type",
                        "application/x-www-form-urlencoded"
                )

                .POST(
                        HttpRequest.BodyPublishers
                                .ofString(
                                        body,
                                        StandardCharsets.UTF_8
                                )
                )

                .build();

        HttpResponse<String> response;

        try {

            response = httpClient.send(
                    request,

                    HttpResponse.BodyHandlers.ofString(
                            StandardCharsets.UTF_8
                    )
            );

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            throw new NotificationDeliveryException(
                    "Telegram delivery interrupted"
            );

        } catch (IOException exception) {

            throw new NotificationDeliveryException(
                    "Telegram connection failed: "
                            + exception.getClass()
                            .getSimpleName()
            );
        }

        if (response.statusCode() != 200) {

            throw new NotificationDeliveryException(
                    "Telegram HTTP error: "
                            + response.statusCode()
            );
        }

        JsonNode result;

        try {

            result = jsonMapper.readTree(
                    response.body()
            );

        } catch (RuntimeException exception) {

            throw new NotificationDeliveryException(
                    "Invalid Telegram API response"
            );
        }

        if (result == null
                || !result.path("ok").isBoolean()
                || !result.path("ok").asBoolean()) {

            throw new NotificationDeliveryException(
                    "Telegram API rejected notification"
            );
        }
    }

    private String encode(String value) {

        return URLEncoder.encode(
                value,
                StandardCharsets.UTF_8
        );
    }

    private String limitMessage(String message) {

        if (message.length()
                <= MAX_MESSAGE_LENGTH) {

            return message;
        }

        int end = MAX_MESSAGE_LENGTH - 3;

        if (Character.isHighSurrogate(
                message.charAt(end - 1))) {

            end--;
        }

        return message.substring(0, end)
                + "...";
    }

    @PreDestroy
    public void shutdown() {

        httpClient.shutdownNow();
    }
}
