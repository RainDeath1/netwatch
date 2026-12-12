
package com.netwatch.snmp.scheduler;

import com.netwatch.snmp.service.InterfaceDiscoveryService;
import com.netwatch.snmp.service.SnmpTargetService;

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
        name = "netwatch.discovery.scheduler.enabled",
        havingValue = "true"
)
public class InterfaceDiscoveryScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    InterfaceDiscoveryScheduler.class
            );

    private final SnmpTargetService targetService;

    private final InterfaceDiscoveryService discoveryService;

    private final AtomicBoolean running =
            new AtomicBoolean(false);

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(
                    Thread.ofVirtual()
                            .name("netwatch-discovery-", 0)
                            .factory()
            );

    public InterfaceDiscoveryScheduler(
            SnmpTargetService targetService,
            InterfaceDiscoveryService discoveryService) {

        this.targetService = targetService;
        this.discoveryService = discoveryService;
    }

    @Scheduled(
            fixedDelayString =
                    "${netwatch.discovery.scheduler.interval-ms:300000}"
    )
    public void tick() {

        if (executor.isShutdown()) {

            return;
        }

        if (!running.compareAndSet(false, true)) {

            log.debug(
                    "Previous interface discovery is still running"
            );

            return;
        }

        try {

            executor.submit(() -> {

                try {

                    discoverInterfaces();

                } catch (RuntimeException exception) {

                    log.error(
                            "Interface discovery cycle failed: {}",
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

    private void discoverInterfaces() {

        List<SnmpTargetService.ScheduledTarget> targets =
                targetService.findDiscoveryTargets();

        for (SnmpTargetService.ScheduledTarget target :
                targets) {

            if (Thread.currentThread().isInterrupted()) {

                return;
            }

            try {

                InterfaceDiscoveryService.DiscoveryResult result =
                        discoveryService.discover(
                                target.deviceId(),
                                target.checkId()
                        );

                log.info(
                        "Interface discovery | device={} "
                                + "| check={} "
                                + "| discovered={} | saved={}",
                        target.deviceId(),
                        target.checkId(),
                        result.discovered(),
                        result.saved()
                );

            } catch (ResponseStatusException exception) {

                log.warn(
                        "Interface discovery skipped "
                                + "| device={} | status={}",
                        target.deviceId(),
                        exception.getStatusCode()
                );

            } catch (RuntimeException exception) {

                log.error(
                        "Interface discovery failed "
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
