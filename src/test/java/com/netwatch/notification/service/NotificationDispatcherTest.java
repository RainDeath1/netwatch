
package com.netwatch.notification.service;

import com.netwatch.common.ExecutionLimits;
import com.netwatch.notification.channel.NotificationDeliveryException;
import com.netwatch.notification.channel.NotificationSender;
import com.netwatch.notification.entity.NotificationJob;
import com.netwatch.notification.enums.NotificationChannel;
import com.netwatch.notification.enums.NotificationEventType;
import com.netwatch.notification.enums.NotificationStatus;
import com.netwatch.notification.repository.NotificationRepository;
import com.netwatch.notification.service.NotificationDispatcher.DispatchResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationDispatcherTest {

    private NotificationRepository repository;

    private NotificationSender emailSender;

    private NotificationSender telegramSender;

    private NotificationDispatcher dispatcher;

    @BeforeEach
    void setUp() {

        repository = mock(NotificationRepository.class);

        emailSender = mock(NotificationSender.class);

        telegramSender = mock(NotificationSender.class);

        when(emailSender.channel())
                .thenReturn(NotificationChannel.EMAIL);

        when(telegramSender.channel())
                .thenReturn(NotificationChannel.TELEGRAM);

        dispatcher = new NotificationDispatcher(
                repository,
                List.of(emailSender, telegramSender), new ExecutionLimits(16, 120, 120, 3)
        );
    }

    @Test
    void shouldSendEmailNotification() {

        NotificationJob job =
                createJob(NotificationChannel.EMAIL, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        when(repository.markSent(
                job.id(),
                job.claimToken()
        )).thenReturn(true);

        assertEquals(
                DispatchResult.SENT,
                dispatcher.dispatchNext()
        );

        verify(emailSender).send(job);

        verify(telegramSender, never())
                .send(any());

        verify(repository).markSent(
                job.id(),
                job.claimToken()
        );

        verify(repository, never())
                .markDeliveryFailed(any(), any(), any());
    }

    @Test
    void shouldSendTelegramNotification() {

        NotificationJob job =
                createJob(NotificationChannel.TELEGRAM, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        when(repository.markSent(
                job.id(),
                job.claimToken()
        )).thenReturn(true);

        assertEquals(
                DispatchResult.SENT,
                dispatcher.dispatchNext()
        );

        verify(telegramSender).send(job);

        verify(emailSender, never())
                .send(any());
    }

    @Test
    void shouldReturnNoJobWhenQueueIsEmpty() {

        when(repository.claimNext())
                .thenReturn(Optional.empty());

        assertEquals(
                DispatchResult.NO_JOB,
                dispatcher.dispatchNext()
        );

        verify(emailSender, never()).send(any());

        verify(telegramSender, never()).send(any());

        verify(repository).claimNext();

        verifyNoMoreInteractions(repository);
    }

    @Test
    void shouldScheduleRetryAfterDeliveryFailure() {

        NotificationJob job =
                createJob(NotificationChannel.EMAIL, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        doThrow(
                new NotificationDeliveryException(
                        "SMTP connection failed"
                )
        ).when(emailSender).send(job);

        when(repository.markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "SMTP connection failed"
        )).thenReturn(true);

        assertEquals(
                DispatchResult.RETRY_SCHEDULED,
                dispatcher.dispatchNext()
        );

        verify(repository).markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "SMTP connection failed"
        );

        verify(repository, never())
                .markSent(any(), any());
    }

    @Test
    void shouldUseCustomAttemptLimit() {
        var singleAttempt = new NotificationDispatcher(repository, List.of(emailSender),
                new ExecutionLimits(4, 60, 60, 1));
        var job = createJob(NotificationChannel.EMAIL, 1);
        when(repository.claimNext()).thenReturn(Optional.of(job));
        doThrow(new NotificationDeliveryException("SMTP unavailable")).when(emailSender).send(job);
        when(repository.markDeliveryFailed(job.id(), job.claimToken(), "SMTP unavailable")).thenReturn(true);
        assertEquals(DispatchResult.FAILED, singleAttempt.dispatchNext());
    }

    @Test
    void shouldFailAfterFinalAttempt() {

        NotificationJob job =
                createJob(NotificationChannel.TELEGRAM, 3);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        doThrow(
                new NotificationDeliveryException(
                        "Telegram unavailable"
                )
        ).when(telegramSender).send(job);

        when(repository.markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "Telegram unavailable"
        )).thenReturn(true);

        assertEquals(
                DispatchResult.FAILED,
                dispatcher.dispatchNext()
        );

        verify(repository).markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "Telegram unavailable"
        );
    }

    @Test
    void shouldHandleMissingSender() {

        NotificationDispatcher incomplete =
                new NotificationDispatcher(
                        repository,
                        List.of(emailSender), new ExecutionLimits(16, 120, 120, 3)
                );

        NotificationJob job =
                createJob(NotificationChannel.TELEGRAM, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        when(repository.markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "Notification channel is not configured"
        )).thenReturn(true);

        assertEquals(
                DispatchResult.RETRY_SCHEDULED,
                incomplete.dispatchNext()
        );

        verify(emailSender, never()).send(any());

        verify(repository).markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "Notification channel is not configured"
        );
    }

    @Test
    void shouldHandleUnexpectedErrorWithoutExposingSecrets() {

        NotificationJob job =
                createJob(NotificationChannel.EMAIL, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        doThrow(
                new IllegalStateException(
                        "Unexpected error: secret-password"
                )
        ).when(emailSender).send(job);

        when(repository.markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "Unexpected delivery error: IllegalStateException"
        )).thenReturn(true);

        assertEquals(
                DispatchResult.RETRY_SCHEDULED,
                dispatcher.dispatchNext()
        );

        verify(repository).markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "Unexpected delivery error: IllegalStateException"
        );
    }

    @Test
    void shouldHandleLostClaimAfterSuccessfulDelivery() {

        NotificationJob job =
                createJob(NotificationChannel.EMAIL, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        when(repository.markSent(
                job.id(),
                job.claimToken()
        )).thenReturn(false);

        assertEquals(
                DispatchResult.CLAIM_LOST,
                dispatcher.dispatchNext()
        );

        verify(emailSender).send(job);

        verify(repository, never())
                .markDeliveryFailed(any(), any(), any());
    }

    @Test
    void shouldHandleLostClaimAfterDeliveryFailure() {

        NotificationJob job =
                createJob(NotificationChannel.EMAIL, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        doThrow(
                new NotificationDeliveryException(
                        "SMTP unavailable"
                )
        ).when(emailSender).send(job);

        when(repository.markDeliveryFailed(
                job.id(),
                job.claimToken(),
                "SMTP unavailable"
        )).thenReturn(false);

        assertEquals(
                DispatchResult.CLAIM_LOST,
                dispatcher.dispatchNext()
        );

        verify(repository, never())
                .markSent(any(), any());
    }

    @Test
    void shouldNotClaimJobWhenThreadIsInterrupted() {

        try {

            Thread.currentThread().interrupt();

            assertEquals(
                    DispatchResult.INTERRUPTED,
                    dispatcher.dispatchNext()
            );

            assertTrue(
                    Thread.currentThread().isInterrupted()
            );

        } finally {

            Thread.interrupted();
        }

        verifyNoInteractions(repository);
    }

    @Test
    void shouldLeaveClaimForRecoveryWhenDeliveryIsInterrupted() {

        NotificationJob job =
                createJob(NotificationChannel.TELEGRAM, 1);

        when(repository.claimNext())
                .thenReturn(Optional.of(job));

        doAnswer(invocation -> {

            Thread.currentThread().interrupt();

            throw new NotificationDeliveryException(
                    "Telegram delivery interrupted"
            );

        }).when(telegramSender).send(job);

        try {

            assertEquals(
                    DispatchResult.INTERRUPTED,
                    dispatcher.dispatchNext()
            );

            assertTrue(
                    Thread.currentThread().isInterrupted()
            );

        } finally {

            Thread.interrupted();
        }

        verify(repository, never())
                .markSent(any(), any());

        verify(repository, never())
                .markDeliveryFailed(any(), any(), any());
    }

    @Test
    void shouldRejectDuplicateSenders() {

        NotificationSender duplicate =
                mock(NotificationSender.class);

        when(duplicate.channel())
                .thenReturn(NotificationChannel.EMAIL);

        assertThrows(
                IllegalStateException.class,

                () -> new NotificationDispatcher(
                        repository,
                        List.of(emailSender, duplicate), new ExecutionLimits(16, 120, 120, 3)
                )
        );
    }

    private NotificationJob createJob(
            NotificationChannel channel,
            int attemptCount) {

        Instant now = Instant.now();

        String recipient =
                channel == NotificationChannel.EMAIL

                        ? "noc@example.test"

                        : "123456789";

        return new NotificationJob(

                1L,
                100L,
                10L,

                channel,

                recipient,

                NotificationEventType.PROBLEM,

                "CPU utilization exceeded threshold",

                NotificationStatus.PROCESSING,

                null,

                attemptCount,

                now,
                now,
                now.plusSeconds(120),

                UUID.randomUUID(),

                now,
                null
        );
    }
}
