
package com.netwatch.snmp.scheduler;

import com.netwatch.snmp.metrics.SnmpSystemMetricsCollector;
import com.netwatch.snmp.service.SnmpTargetService;
import com.netwatch.snmp.service.SystemMetricsCollectionService;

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
        name = "netwatch.system-metrics.scheduler.enabled",
        havingValue = "true"
)
public class SystemMetricsScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    SystemMetricsScheduler.class
            );

    private final SnmpTargetService targetService;

    private final SystemMetricsCollectionService collectionService;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(
                    Thread.ofVirtual()
                            .name("netwatch-system-", 0)
                            .factory()
            );

    public SystemMetricsScheduler(
            SnmpTargetService targetService,
            SystemMetricsCollectionService collectionService) {

        this.targetService = targetService;
        this.collectionService = collectionService;
    }

    @Scheduled(
            fixedDelayString =
                    "${netwatch.system-metrics.scheduler.interval-ms:60000}"
    )
    public void tick() {

        if (executor.isShutdown()) {

            return;
        }

        if (!running.compareAndSet(false, true)) {

            log.debug(
                    "Previous system metrics collection is still running"
            );

            return;
        }

        try {

            executor.submit(() -> {

                try {

                    collectMetrics();

                } catch (RuntimeException exception) {

                    log.error(
                            "System metrics collection cycle failed: {}",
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
                targetService.findDiscoveryTargets();

        for (SnmpTargetService.ScheduledTarget target :
                targets) {

            if (Thread.currentThread().isInterrupted()) {

                return;
            }

            try {

                SnmpSystemMetricsCollector.CollectionResult result =
                        collectionService.collect(
                                target.deviceId(),
                                target.checkId()
                        );

                log.info(
                        "System metrics | device={} "
                                + "| check={} | saved={}",
                        target.deviceId(),
                        target.checkId(),
                        result.savedMetrics()
                );

            } catch (ResponseStatusException exception) {

                log.warn(
                        "System metrics collection skipped "
                                + "| device={} | status={}",
                        target.deviceId(),
                        exception.getStatusCode()
                );

            } catch (RuntimeException exception) {

                log.error(
                        "System metrics collection failed "
                                + "| device={} | error={}",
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
