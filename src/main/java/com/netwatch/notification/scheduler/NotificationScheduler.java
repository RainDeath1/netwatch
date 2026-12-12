
package com.netwatch.notification.scheduler;

import com.netwatch.notification.service.NotificationDispatcher;
import com.netwatch.notification.service.NotificationDispatcher.DispatchResult;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import org.springframework.context.annotation.Configuration;

import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import java.util.concurrent.atomic.AtomicBoolean;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        name = "netwatch.notification.scheduler.enabled",
        havingValue = "true"
)
public class NotificationScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    NotificationScheduler.class
            );

    private static final int MAX_JOBS_PER_CYCLE = 20;

    private final NotificationDispatcher dispatcher;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(
                    Thread.ofVirtual()
                            .name("netwatch-notification-", 0)
                            .factory()
            );

    public NotificationScheduler(
            NotificationDispatcher dispatcher) {

        this.dispatcher = dispatcher;
    }

    @Scheduled(
            fixedDelayString =
                    "${netwatch.notification.scheduler.interval-ms:5000}"
    )
    public void tick() {

        if (executor.isShutdown()) {

            return;
        }

        if (!running.compareAndSet(false, true)) {

            return;
        }

        try {

            executor.submit(() -> {

                try {

                    processNotifications();

                } catch (RuntimeException exception) {

                    log.error(
                            "Notification cycle failed | error={}",
                            exception.getClass().getSimpleName()
                    );

                } finally {

                    running.set(false);
                }
            });

        } catch (RejectedExecutionException exception) {

            running.set(false);
        }
    }

    private void processNotifications() {

        int processed = 0;

        int sent = 0;

        int retryScheduled = 0;

        int failed = 0;

        int claimLost = 0;

        for (int i = 0; i < MAX_JOBS_PER_CYCLE; i++) {

            if (Thread.currentThread().isInterrupted()) {

                break;
            }

            DispatchResult result =
                    dispatcher.dispatchNext();

            if (result == DispatchResult.NO_JOB
                    || result == DispatchResult.INTERRUPTED) {

                break;
            }

            processed++;

            switch (result) {

                case SENT -> sent++;

                case RETRY_SCHEDULED -> retryScheduled++;

                case FAILED -> failed++;

                case CLAIM_LOST -> claimLost++;

                default -> {
                }
            }
        }

        if (processed > 0) {

            log.info(
                    "Notification cycle | processed={} "
                            + "| sent={} "
                            + "| retries={} "
                            + "| failed={} "
                            + "| claimLost={}",

                    processed,
                    sent,
                    retryScheduled,
                    failed,
                    claimLost
            );
        }
    }

    @PreDestroy
    public void shutdown() {

        executor.shutdownNow();
    }
}
