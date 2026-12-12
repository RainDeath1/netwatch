
package com.netwatch.trigger.entity;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.trigger.enums.TriggerOperator;
import com.netwatch.trigger.enums.TriggerState;

import java.math.BigDecimal;
import java.time.Instant;

public record MetricTrigger(

        Long id,
        Long deviceId,
        Long interfaceId,

        String name,
        String description,
        String metricName,

        TriggerOperator comparisonOperator,

        BigDecimal thresholdValue,
        BigDecimal recoveryValue,

        IncidentSeverity severity,

        int requiredSamples,
        int recoverySamples,

        boolean enabled,

        TriggerState state,

        int breachCount,
        int recoveryCount,

        Long lastMetricId,
        Instant lastMetricCollectedAt,

        BigDecimal lastValue,
        Instant lastEvaluatedAt,

        Instant createdAt,
        Instant updatedAt

) {

    public record Definition(

            Long deviceId,
            Long interfaceId,

            String name,
            String description,
            String metricName,

            TriggerOperator comparisonOperator,

            BigDecimal thresholdValue,
            BigDecimal recoveryValue,

            IncidentSeverity severity,

            int requiredSamples,
            int recoverySamples,

            boolean enabled

    ) {
    }
}
