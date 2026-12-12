
package com.netwatch.snmp.scheduler;

import com.netwatch.snmp.metrics.SnmpTrafficCollector;
import com.netwatch.snmp.service.SnmpTargetService;
import com.netwatch.snmp.service.TrafficCollectionService;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        name = "netwatch.metrics.scheduler.enabled",
        havingValue = "true"
)
public class TrafficMetricsScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    TrafficMetricsScheduler.class
            );

    private final SnmpTargetService targetService;

    private final TrafficCollectionService collectionService;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(
                    Thread.ofVirtual()
                            .name("netwatch-metrics-", 0)
                            .factory()
            );

    public TrafficMetricsScheduler(
            SnmpTargetService targetService,
            TrafficCollectionService collectionService) {

        this.targetService = targetService;
        this.collectionService = collectionService;
    }

    @Scheduled(
            fixedDelayString =
                    "${netwatch.metrics.scheduler.interval-ms:60000}"
    )
    public void tick() {

        if (executor.isShutdown()) {

            return;
        }

        if (!running.compareAndSet(false, true)) {

            log.debug(
                    "Previous traffic collection is still running"
            );

            return;
        }

        try {

            executor.submit(() -> {

                try {

                    collectMetrics();

                } catch (RuntimeException exception) {

                    log.error(
                            "Traffic collection cycle failed: {}",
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

    private void collectMetrics() {

        List<SnmpTargetService.ScheduledTarget> targets =
                targetService.findScheduledTargets();

        for (SnmpTargetService.ScheduledTarget target :
                targets) {

            if (Thread.currentThread().isInterrupted()) {

                return;
            }

            try {

                SnmpTrafficCollector.CollectionResult result =
                        collectionService.collect(
                                target.deviceId(),
                                target.checkId()
                        );

                log.info(
                        "Traffic metrics | device={} | check={} "
                                + "| interfaces={} | saved={}",
                        target.deviceId(),
                        target.checkId(),
                        result.collectedInterfaces(),
                        result.savedMetrics()
                );

            } catch (ResponseStatusException exception) {

                log.warn(
                        "Traffic collection skipped | device={} "
                                + "| status={}",
                        target.deviceId(),
                        exception.getStatusCode()
                );

            } catch (RuntimeException exception) {

                log.error(
                        "Traffic collection failed | device={} "
                                + "| error={}",
                        target.deviceId(),
                        exception.getClass().getSimpleName()
                );
            }
        }
    }

    @PreDestroy
    public void shutdown() {

        executor.shutdownNow();
    }
}
