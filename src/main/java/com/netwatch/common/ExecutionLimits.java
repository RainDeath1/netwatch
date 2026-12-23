package com.netwatch.common;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("netwatch.limits")
public record ExecutionLimits(int parallelChecks, int checkLeaseSeconds,
                              int deliveryLeaseSeconds, int deliveryAttempts) {
    public ExecutionLimits {
        if (parallelChecks < 1 || parallelChecks > 1000) {
            throw new IllegalArgumentException("parallel-checks must be in 1..1000");
        }
        if (checkLeaseSeconds < 1 || deliveryLeaseSeconds < 1 || deliveryAttempts < 1) {
            throw new IllegalArgumentException("Lease durations and delivery attempts must be positive");
        }
    }
}
