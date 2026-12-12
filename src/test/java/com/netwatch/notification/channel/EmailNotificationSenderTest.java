
package com.netwatch.notification.channel;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailNotificationSenderTest {

    private ObjectProvider<JavaMailSender> provider;

    private JavaMailSender mailSender;

    private EmailNotificationSender sender;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {

        provider = mock(ObjectProvider.class);

        mailSender = mock(JavaMailSender.class);

        when(provider.getIfAvailable())
                .thenReturn(mailSender);

        sender = new EmailNotificationSender(
                provider,
                "netwatch@example.test"
        );
    }

    @Test
    void shouldSupportEmailChannel() {

        assertEquals(
                NotificationChannel.EMAIL,
                sender.channel()
        );
    }

    @Test
    void shouldSendEmailNotification() {

        NotificationJob job =
                createJob(NotificationChannel.EMAIL);

        sender.send(job);

        ArgumentCaptor<SimpleMailMessage> captor =
                ArgumentCaptor.forClass(
                        SimpleMailMessage.class
                );

        verify(mailSender).send(captor.capture());

        SimpleMailMessage message = captor.getValue();

        assertEquals(
                "netwatch@example.test",
                message.getFrom()
        );

        assertArrayEquals(
                new String[]{"noc@example.test"},
                message.getTo()
        );

        assertEquals(
                "[NetWatch] PROBLEM | Incident #100",
                message.getSubject()
        );

        assertEquals(
                "CPU utilization exceeded threshold",
                message.getText()
        );
    }

    @Test
    void shouldRejectWrongChannel() {

        NotificationJob job =
                createJob(NotificationChannel.TELEGRAM);

        assertThrows(
                NotificationDeliveryException.class,
                () -> sender.send(job)
        );

        verifyNoInteractions(mailSender);
    }

    @Test
    void shouldRejectMissingSenderAddress() {

        EmailNotificationSender unconfigured =
                new EmailNotificationSender(
                        provider,
                        ""
                );

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,
                        () -> unconfigured.send(
                                createJob(NotificationChannel.EMAIL)
                        )
                );

        assertEquals(
                "Email sender address is not configured",
                exception.getMessage()
        );

        verifyNoInteractions(mailSender);
    }

    @Test
    void shouldRejectMissingSmtpConfiguration() {

        when(provider.getIfAvailable())
                .thenReturn(null);

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,
                        () -> sender.send(
                                createJob(NotificationChannel.EMAIL)
                        )
                );

        assertEquals(
                "SMTP server is not configured",
                exception.getMessage()
        );

        verifyNoInteractions(mailSender);
    }

    @Test
    void shouldHandleSmtpFailureWithoutExposingSecrets() {

        doThrow(
                new MailSendException(
                        "Connection failed: secret-password"
                )
        ).when(mailSender)
                .send(any(SimpleMailMessage.class));

        NotificationDeliveryException exception =
                assertThrows(
                        NotificationDeliveryException.class,
                        () -> sender.send(
                                createJob(NotificationChannel.EMAIL)
                        )
                );

        assertEquals(
                "SMTP delivery failed: MailSendException",
                exception.getMessage()
        );

        assertFalse(
                exception.getMessage()
                        .contains("secret-password")
        );
    }

    private NotificationJob createJob(
            NotificationChannel channel) {

        Instant now = Instant.now();

        return new NotificationJob(

                1L,
                100L,
                10L,

                channel,

                "noc@example.test",

                NotificationEventType.PROBLEM,

                "CPU utilization exceeded threshold",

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
}
