
package com.netwatch.notification.channel;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import java.net.URLDecoder;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import java.time.Duration;
import java.time.Instant;

import java.util.UUID;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TelegramNotificationSenderTest {

    private static final String TEST_TOKEN =
            "123456:TEST_TOKEN";

    private HttpClient httpClient;

    private HttpResponse<String> response;

    private TelegramNotificationSender sender;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {

        httpClient = mock(HttpClient.class);

        response = mock(HttpResponse.class);

        sender = new TelegramNotificationSender(
                TEST_TOKEN,
                httpClient
        );
    }

    @Test
    void shouldSupportTelegramChannel() {

        assertEquals(
                NotificationChannel.TELEGRAM,
                sender.channel()
        );
    }

    @Test
    void shouldSendTelegramNotification()
            throws Exception {

        mockResponse(
                200,
                """
                {
                    "ok": true,
                    "result": {
                        "message_id": 100
                    }
                }
                """
        );

        String text = "CPU 95% & RAM\nТест";

        sender.send(
                createJob(
                        NotificationChannel.TELEGRAM,
                        text
                )
        );

        ArgumentCaptor<HttpRequest> captor =
                ArgumentCaptor.forClass(
                        HttpRequest.class
                );

        verify(httpClient).send(
                captor.capture(),

                ArgumentMatchers
                        .<HttpResponse.BodyHandler<String>>any()
        );

        HttpRequest request = captor.getValue();

        assertEquals(
                "POST",
                request.method()
        );

        assertEquals(
                "https",
                request.uri().getScheme()
        );

        assertEquals(
                "api.telegram.org",
                request.uri().getHost()
        );

        assertEquals(
                "/bot" + TEST_TOKEN + "/sendMessage",
                request.uri().getPath()
        );

        assertEquals(
                Duration.ofSeconds(15),
                request.timeout().orElseThrow()
        );

        assertEquals(
                "application/x-www-form-urlencoded",

                request.headers()
                        .firstValue("Content-Type")
                        .orElseThrow()
        );

        String body = readBody(request);

        assertTrue(body.contains("%26"));

        assertEquals(
                "chat_id=-1001234567890&text=" + text,

                URLDecoder.decode(
                        body,
                        StandardCharsets.UTF_8
                )
        );
    }

    @Test
    void shouldRejectWrongChannel() {

        assertThrows(
                NotificationDeliveryException.class,

                () -> sender.send(
                        createJob(
                                NotificationChannel.EMAIL,
                                "Test notification"
                        )
                )
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldRejectInvalidBotToken() {

        TelegramNotificationSender invalid =
                new TelegramNotificationSender(
                        "",
                        httpClient
                );

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,

                        () -> invalid.send(
                                defaultJob()
                        )
                );

        assertEquals(
                "Telegram bot token is missing or invalid",
                exception.getMessage()
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldRejectEmptyMessage() {

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,

                        () -> sender.send(
                                createJob(
                                        NotificationChannel.TELEGRAM,
                                        ""
                                )
                        )
                );

        assertEquals(
                "Telegram message is empty",
                exception.getMessage()
        );

        verifyNoInteractions(httpClient);
    }

    @Test
    void shouldHandleHttpError()
            throws Exception {

        mockResponse(
                429,
                """
                {
                    "ok": false,
                    "description": "Too Many Requests"
                }
                """
        );

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,

                        () -> sender.send(
                                defaultJob()
                        )
                );

        assertEquals(
                "Telegram HTTP error: 429",
                exception.getMessage()
        );
    }

    @Test
    void shouldHandleRejectedNotification()
            throws Exception {

        mockResponse(
                200,
                """
                {
                    "ok": false,
                    "description": "Chat not found"
                }
                """
        );

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,

                        () -> sender.send(
                                defaultJob()
                        )
                );

        assertEquals(
                "Telegram API rejected notification",
                exception.getMessage()
        );
    }

    @Test
    void shouldHandleInvalidJsonResponse()
            throws Exception {

        mockResponse(
                200,
                "invalid json response"
        );

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,

                        () -> sender.send(
                                defaultJob()
                        )
                );

        assertEquals(
                "Invalid Telegram API response",
                exception.getMessage()
        );
    }

    @Test
    void shouldHandleConnectionFailureWithoutExposingToken()
            throws Exception {

        when(
                httpClient.send(
                        any(HttpRequest.class),

                        ArgumentMatchers
                                .<HttpResponse.BodyHandler<String>>any()
                )
        ).thenThrow(
                new IOException(
                        "Connection failed: " + TEST_TOKEN
                )
        );

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,

                        () -> sender.send(
                                defaultJob()
                        )
                );

        assertEquals(
                "Telegram connection failed: IOException",
                exception.getMessage()
        );

        assertFalse(
                exception.getMessage()
                        .contains(TEST_TOKEN)
        );
    }

    @Test
    void shouldPreserveThreadInterrupt()
            throws Exception {

        when(
                httpClient.send(
                        any(HttpRequest.class),

                        ArgumentMatchers
                                .<HttpResponse.BodyHandler<String>>any()
                )
        ).thenThrow(
                new InterruptedException(
                        "Test interruption"
                )
        );

        try {

            NotificationDeliveryException exception =
                    assertThrows(
                            NotificationDeliveryException.class,

                            () -> sender.send(
                                    defaultJob()
                            )
                    );

            assertEquals(
                    "Telegram delivery interrupted",
                    exception.getMessage()
            );

            assertTrue(
                    Thread.currentThread()
                            .isInterrupted()
            );

        } finally {

            Thread.interrupted();
        }
    }

    private void mockResponse(
            int status,
            String body) throws Exception {

        when(response.statusCode())
                .thenReturn(status);

        when(response.body())
                .thenReturn(body);

        when(
                httpClient.send(
                        any(HttpRequest.class),

                        ArgumentMatchers
                                .<HttpResponse.BodyHandler<String>>any()
                )
        ).thenReturn(response);
    }

    private NotificationJob defaultJob() {

        return createJob(
                NotificationChannel.TELEGRAM,
                "CPU utilization exceeded threshold"
        );
    }

    private NotificationJob createJob(
            NotificationChannel channel,
            String message) {

        Instant now = Instant.now();

        return new NotificationJob(

                1L,
                100L,
                10L,

                channel,

                "-1001234567890",

                NotificationEventType.PROBLEM,

                message,

                NotificationStatus.PROCESSING,

                null,

                1,

                now,
                now,
                now.plusSeconds(120),

                UUID.randomUUID(),

                now,
                null
        );
    }

    private String readBody(
            HttpRequest request) throws Exception {

        ByteArrayOutputStream output =
                new ByteArrayOutputStream();

        CompletableFuture<String> result =
                new CompletableFuture<>();

        request.bodyPublisher()
                .orElseThrow()
                .subscribe(
                        new Flow.Subscriber<ByteBuffer>() {

                            @Override
                            public void onSubscribe(
                                    Flow.Subscription subscription) {

                                subscription.request(
                                        Long.MAX_VALUE
                                );
                            }

                            @Override
                            public void onNext(
                                    ByteBuffer buffer) {

                                byte[] bytes =
                                        new byte[buffer.remaining()];

                                buffer.get(bytes);

                                output.writeBytes(bytes);
                            }

                            @Override
                            public void onError(
                                    Throwable throwable) {

                                result.completeExceptionally(
                                        throwable
                                );
                            }

                            @Override
                            public void onComplete() {

                                result.complete(
                                        output.toString(
                                                StandardCharsets.UTF_8
                                        )
                                );
                            }
                        }
                );

        return result.get(
                5,
                TimeUnit.SECONDS
        );
    }
}
