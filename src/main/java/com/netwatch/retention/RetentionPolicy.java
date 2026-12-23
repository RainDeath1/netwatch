package com.netwatch.retention;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("netwatch.retention")
public record RetentionPolicy(int checkDays, int metricDays, int batchSize) {
    public RetentionPolicy {
        if (checkDays < 1 || metricDays < 1 || batchSize < 1 || batchSize > 100000) {
            throw new IllegalArgumentException("Retention days must be positive and batch-size must be in 1..100000");
        }
    }
}
