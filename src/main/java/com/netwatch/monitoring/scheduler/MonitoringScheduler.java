
package com.netwatch.monitoring.scheduler;

import com.netwatch.common.ExecutionLimits;
import com.netwatch.probe.executor.ProbeExecutor;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(
        name = "netwatch.scheduler.enabled",
        havingValue = "true"
)
public class MonitoringScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(
                    MonitoringScheduler.class
            );

    private final CheckClaimService claimService;
    private final CheckCompletionService completionService;
    private final ProbeExecutor probeExecutor;

    private final ExecutorService executor =
            Executors.newVirtualThreadPerTaskExecutor();

    private final Semaphore permits;

    public MonitoringScheduler(
            CheckClaimService claimService,
            CheckCompletionService completionService,
            ProbeExecutor probeExecutor,
            ExecutionLimits limits) {

        this.permits = new Semaphore(limits.parallelChecks());
        this.claimService = claimService;
        this.completionService = completionService;
        this.probeExecutor = probeExecutor;
    }

    @Scheduled(fixedDelay = 1000)
    public synchronized void tick() {

        if (executor.isShutdown()) {
            return;
        }

        int available = permits.availablePermits();

        if (available == 0) {
            return;
        }

        for (ScheduledCheck check :
                claimService.claimDueChecks(available)) {

            if (!permits.tryAcquire()) {
                break;
            }

            try {

                executor.submit(() -> {

                    try {
                        executeCheck(check);

                    } catch (RuntimeException exception) {

                        log.error(
                                "Check {} execution failed",
                                check.checkId(),
                                exception
                        );

                    } finally {
                        permits.release();
                    }
                });

            } catch (RuntimeException exception) {

                permits.release();

                log.error(
                        "Unable to submit check {}",
                        check.checkId(),
                        exception
                );
            }
        }
    }

    private void executeCheck(ScheduledCheck check) {

        ProbeTarget target = new ProbeTarget(
                check.host(),
                check.port(),
                check.endpoint(),
                check.timeoutMs(),
                check.deviceId()
        );

        ProbeResult result;

        try {

            result = probeExecutor.execute(
                    check.checkType(),
                    target
            );

        } catch (RuntimeException exception) {

            log.error(
                    "Probe {} failed",
                    check.checkId(),
                    exception
            );

            result = ProbeResult.unknown(
                    "Internal probe execution error"
            );
        }

        boolean saved = completionService.complete(
                check,
                result
        );

        if (saved) {

            log.info(
                    "Check {} | {} | {} | {} | duration={} ms",
                    check.checkId(),
                    check.checkType(),
                    check.host(),
                    result.status(),
                    result.durationMs()
            );

        } else {

            log.warn(
                    "Stale result discarded for check {}",
                    check.checkId()
            );
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
