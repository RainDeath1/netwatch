
package com.netwatch.trigger.scheduler;

import com.netwatch.trigger.repository.TriggerRepository;

import com.netwatch.trigger.service.TriggerEvaluationService;
import com.netwatch.trigger.service.TriggerEvaluationService.EvaluationResult;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.List;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import java.util.concurrent.atomic.AtomicBoolean;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        name = "netwatch.trigger.scheduler.enabled",
        havingValue = "true"
)
public class TriggerScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    TriggerScheduler.class
            );

    private final TriggerRepository repository;

    private final TriggerEvaluationService evaluationService;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(
                    Thread.ofVirtual()
                            .name("netwatch-trigger-", 0)
                            .factory()
            );

    public TriggerScheduler(
            TriggerRepository repository,
            TriggerEvaluationService evaluationService) {

        this.repository = repository;
        this.evaluationService = evaluationService;
    }

    @Scheduled(
            fixedDelayString =
                    "${netwatch.trigger.scheduler.interval-ms:5000}"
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

                    evaluateTriggers();

                } catch (RuntimeException exception) {

                    log.error(
                            "Trigger evaluation cycle failed",
                            exception
                    );

                } finally {

                    running.set(false);
                }
            });

        } catch (RejectedExecutionException exception) {

            running.set(false);
        }
    }

    private void evaluateTriggers() {

        List<Long> triggerIds =
                repository.findEnabledIds();

        for (Long triggerId : triggerIds) {

            if (Thread.currentThread().isInterrupted()) {

                return;
            }

            try {

                EvaluationResult result =
                        evaluationService.evaluate(
                                triggerId
                        );

                if (result.processedSamples() > 0) {

                    log.info(
                            "Trigger evaluation | trigger={} "
                                    + "| samples={} "
                                    + "| opened={} "
                                    + "| resolved={}",

                            triggerId,

                            result.processedSamples(),

                            result.openedIncidents(),

                            result.resolvedIncidents()
                    );
                }

            } catch (RuntimeException exception) {

                log.error(
                        "Trigger evaluation failed | trigger={}",
                        triggerId,
                        exception
                );
            }
        }
    }

    @PreDestroy
    public void shutdown() {

        executor.shutdownNow();
    }
}
