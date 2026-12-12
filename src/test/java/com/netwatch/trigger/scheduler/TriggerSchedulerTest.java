
package com.netwatch.trigger.scheduler;

import com.netwatch.trigger.repository.TriggerRepository;
import com.netwatch.trigger.service.TriggerEvaluationService;
import com.netwatch.trigger.service.TriggerEvaluationService.EvaluationResult;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TriggerSchedulerTest {

    private TriggerRepository repository;

    private TriggerEvaluationService evaluationService;

    private TriggerScheduler scheduler;

    @BeforeEach
    void setUp() {

        repository = mock(TriggerRepository.class);

        evaluationService =
                mock(TriggerEvaluationService.class);

        scheduler = new TriggerScheduler(
                repository,
                evaluationService
        );

        when(repository.findEnabledIds())
                .thenReturn(List.of(1L, 2L));

        when(evaluationService.evaluate(1L))
                .thenReturn(result(1L));

        when(evaluationService.evaluate(2L))
                .thenReturn(result(2L));
    }

    @AfterEach
    void tearDown() {

        scheduler.shutdown();
    }

    @Test
    void shouldEvaluateAllEnabledTriggers() {

        scheduler.tick();

        verify(evaluationService, timeout(5000))
                .evaluate(1L);

        verify(evaluationService, timeout(5000))
                .evaluate(2L);
    }

    @Test
    void shouldContinueAfterTriggerFailure() {

        when(evaluationService.evaluate(1L))
                .thenThrow(
                        new IllegalStateException(
                                "Test trigger failure"
                        )
                );

        scheduler.tick();

        verify(evaluationService, timeout(5000))
                .evaluate(1L);

        verify(evaluationService, timeout(5000))
                .evaluate(2L);
    }

    @Test
    void shouldPreventOverlappingCycles()
            throws Exception {

        CountDownLatch started =
                new CountDownLatch(1);

        CountDownLatch release =
                new CountDownLatch(1);

        when(evaluationService.evaluate(1L))
                .thenAnswer(invocation -> {

                    started.countDown();

                    if (!release.await(
                            5,
                            TimeUnit.SECONDS)) {

                        throw new IllegalStateException(
                                "Test evaluation timed out"
                        );
                    }

                    return result(1L);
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

            verify(repository, times(1))
                    .findEnabledIds();

        } finally {

            release.countDown();
        }

        verify(evaluationService, timeout(5000))
                .evaluate(2L);

        verify(repository, after(300).times(1))
                .findEnabledIds();

        verify(evaluationService, times(1))
                .evaluate(1L);
    }

    @Test
    void shouldNotEvaluateAfterShutdown() {

        scheduler.shutdown();

        scheduler.tick();

        verifyNoInteractions(repository);
        verifyNoInteractions(evaluationService);
    }

    private EvaluationResult result(Long triggerId) {

        return new EvaluationResult(
                triggerId,
                3,
                1,
                0
        );
    }
}
