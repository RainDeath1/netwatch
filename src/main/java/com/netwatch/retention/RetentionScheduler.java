package com.netwatch.retention;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "netwatch.retention.enabled", havingValue = "true")
@EnableConfigurationProperties(RetentionPolicy.class)
public class RetentionScheduler {
    private static final Logger log = LoggerFactory.getLogger(RetentionScheduler.class);
    private final RetentionRepository repository;
    private final RetentionPolicy policy;

    public RetentionScheduler(RetentionRepository repository, RetentionPolicy policy) {
        this.repository = repository;
        this.policy = policy;
    }

    @Scheduled(cron = "${netwatch.retention.cron}", zone = "UTC")
    public void clean() {
        int checks = repository.deleteOldChecks(policy.checkDays(), policy.batchSize());
        int metrics = repository.deleteOldMetrics(policy.metricDays(), policy.batchSize());
        if (checks + metrics > 0) {
            log.info("Expired history removed: check_results={}, metrics={}", checks, metrics);
        }
    }
}
