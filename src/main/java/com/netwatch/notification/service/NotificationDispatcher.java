
package com.netwatch.notification.service;

import com.netwatch.common.ExecutionLimits;
import com.netwatch.notification.channel.NotificationSender;
import com.netwatch.notification.channel.NotificationDeliveryException;

import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.repository.NotificationRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationDispatcher {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NotificationDispatcher.class
            );

    private final ExecutionLimits limits;
    private final NotificationRepository repository;

    private final Map<NotificationChannel, NotificationSender> senders;

    public NotificationDispatcher(
            NotificationRepository repository,
            List<NotificationSender> notificationSenders,
            ExecutionLimits limits) {

        this.limits = limits;
        this.repository = repository;

        Map<NotificationChannel, NotificationSender> registry =
                new EnumMap<>(NotificationChannel.class);

        for (NotificationSender sender : notificationSenders) {

            NotificationSender previous =
                    registry.putIfAbsent(
                            sender.channel(),
                            sender
                    );

            if (previous != null) {

                throw new IllegalStateException(
                        "Duplicate notification sender: "
                                + sender.channel()
                );
            }
        }

        this.senders = Map.copyOf(registry);
    }

    public DispatchResult dispatchNext() {

        if (Thread.currentThread().isInterrupted()) {

            return DispatchResult.INTERRUPTED;
        }

        NotificationJob job =
                repository.claimNext()
                        .orElse(null);

        if (job == null) {

            return DispatchResult.NO_JOB;
        }

        NotificationSender sender =
                senders.get(job.channel());

        if (sender == null) {

            return handleFailure(
                    job,
                    "Notification channel is not configured"
            );
        }

        try {

            sender.send(job);

        } catch (NotificationDeliveryException exception) {

            if (Thread.currentThread().isInterrupted()) {

                return DispatchResult.INTERRUPTED;
            }

            return handleFailure(
                    job,
                    exception.getMessage()
            );

        } catch (RuntimeException exception) {

            if (Thread.currentThread().isInterrupted()) {

                return DispatchResult.INTERRUPTED;
            }

            return handleFailure(
                    job,
                    "Unexpected delivery error: "
                            + exception.getClass()
                            .getSimpleName()
            );
        }

        boolean updated = repository.markSent(
                job.id(),
                job.claimToken()
        );

        if (!updated) {

            log.warn(
                    "Notification claim lost | id={}",
                    job.id()
            );

            return DispatchResult.CLAIM_LOST;
        }

        log.info(
                "Notification sent | id={} "
                        + "| incident={} "
                        + "| channel={} "
                        + "| event={} "
                        + "| attempt={}",

                job.id(),
                job.incidentId(),
                job.channel(),
                job.eventType(),
                job.attemptCount()
        );

        return DispatchResult.SENT;
    }

    private DispatchResult handleFailure(
            NotificationJob job,
            String errorMessage) {

        boolean updated =
                repository.markDeliveryFailed(
                        job.id(),
                        job.claimToken(),
                        errorMessage
                );

        if (!updated) {

            log.warn(
                    "Notification claim lost | id={}",
                    job.id()
            );

            return DispatchResult.CLAIM_LOST;
        }

        boolean exhausted =
                job.attemptCount() >= limits.deliveryAttempts();

        log.warn(
                "Notification delivery failed | id={} "
                        + "| incident={} "
                        + "| channel={} "
                        + "| attempt={} "
                        + "| exhausted={}",

                job.id(),
                job.incidentId(),
                job.channel(),
                job.attemptCount(),
                exhausted
        );

        return exhausted
                ? DispatchResult.FAILED
                : DispatchResult.RETRY_SCHEDULED;
    }

    public enum DispatchResult {

        NO_JOB,

        SENT,

        RETRY_SCHEDULED,

        FAILED,

        CLAIM_LOST,

        INTERRUPTED
    }
}
