
package com.netwatch.notification.channel;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import org.springframework.stereotype.Component;

@Component
public class EmailNotificationSender
        implements NotificationSender {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    private final String from;

    public EmailNotificationSender(

            ObjectProvider<JavaMailSender> mailSenderProvider,

            @Value("${netwatch.notification.email.from:}")
            String from) {

        this.mailSenderProvider = mailSenderProvider;
        this.from = from.trim();
    }

    @Override
    public NotificationChannel channel() {

        return NotificationChannel.EMAIL;
    }

    @Override
    public void send(NotificationJob job) {

        if (job.channel() != channel()) {

            throw new NotificationDeliveryException(
                    "Invalid notification channel"
            );
        }

        if (from.isBlank()) {

            throw new NotificationDeliveryException(
                    "Email sender address is not configured"
            );
        }

        JavaMailSender mailSender =
                mailSenderProvider.getIfAvailable();

        if (mailSender == null) {

            throw new NotificationDeliveryException(
                    "SMTP server is not configured"
            );
        }

        SimpleMailMessage message =
                new SimpleMailMessage();

        message.setFrom(from);

        message.setTo(job.recipient());

        message.setSubject(
                "[NetWatch] "
                        + job.eventType().name()
                        + " | Incident #"
                        + job.incidentId()
        );

        message.setText(job.message());

        try {

            mailSender.send(message);

        } catch (MailException exception) {

            throw new NotificationDeliveryException(
                    "SMTP delivery failed: "
                            + exception.getClass()
                            .getSimpleName()
            );
        }
    }
}
