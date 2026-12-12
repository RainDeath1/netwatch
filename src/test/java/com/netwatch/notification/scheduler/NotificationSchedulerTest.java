
package com.netwatch.notification.scheduler;

import com.netwatch.notification.service.NotificationDispatcher;
import com.netwatch.notification.service.NotificationDispatcher.DispatchResult;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationSchedulerTest {

    private NotificationDispatcher dispatcher;

    private NotificationScheduler scheduler;

    @BeforeEach
    void setUp() {

        dispatcher = mock(NotificationDispatcher.class);

        scheduler = new NotificationScheduler(
                dispatcher
        );
    }

    @AfterEach
    void tearDown() {

        scheduler.shutdown();
    }

    @Test
    void shouldStopWhenQueueIsEmpty() {

        when(dispatcher.dispatchNext())
                .thenReturn(DispatchResult.NO_JOB);

        scheduler.tick();

        verify(dispatcher, timeout(5000))
                .dispatchNext();

        verify(dispatcher, after(300).times(1))
                .dispatchNext();
    }

    @Test
    void shouldProcessMultipleNotifications() {

        when(dispatcher.dispatchNext())
                .thenReturn(

                        DispatchResult.SENT,

                        DispatchResult.RETRY_SCHEDULED,

                        DispatchResult.FAILED,

                        DispatchResult.CLAIM_LOST,

                        DispatchResult.SENT,

                        DispatchResult.NO_JOB
                );

        scheduler.tick();

        verify(dispatcher, timeout(5000).times(6))
                .dispatchNext();

        verify(dispatcher, after(300).times(6))
                .dispatchNext();
    }

    @Test
    void shouldLimitJobsPerCycle() {

        when(dispatcher.dispatchNext())
                .thenReturn(DispatchResult.SENT);

        scheduler.tick();

        verify(dispatcher, timeout(5000).times(20))
                .dispatchNext();

        verify(dispatcher, after(300).times(20))
                .dispatchNext();
    }

    @Test
    void shouldPreventOverlappingCycles()
            throws Exception {

        CountDownLatch started =
                new CountDownLatch(1);

        CountDownLatch release =
                new CountDownLatch(1);

        when(dispatcher.dispatchNext())
                .thenAnswer(invocation -> {

                    started.countDown();

                    if (!release.await(
                            5,
                            TimeUnit.SECONDS
                    )) {

                        throw new IllegalStateException(
                                "Test dispatch timed out"
                        );
                    }

                    return DispatchResult.NO_JOB;
                });

        scheduler.tick();

        try {

            assertTrue(
                    started.await(
                            5,
                            TimeUnit.SECONDS
                    )
            );

            scheduler.tick();
            scheduler.tick();

            verify(dispatcher, times(1))
                    .dispatchNext();

        } finally {

            release.countDown();
        }

        verify(dispatcher, after(300).times(1))
                .dispatchNext();
    }

    @Test
    void shouldStopWhenDispatcherIsInterrupted() {

        when(dispatcher.dispatchNext())
                .thenReturn(
                        DispatchResult.INTERRUPTED
                );

        scheduler.tick();

        verify(dispatcher, timeout(5000))
                .dispatchNext();

        verify(dispatcher, after(300).times(1))
                .dispatchNext();
    }

    @Test
    void shouldNotProcessNotificationsAfterShutdown() {

        scheduler.shutdown();

        scheduler.tick();

        verifyNoInteractions(dispatcher);
    }
}
