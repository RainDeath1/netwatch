
package com.netwatch.trigger.dto;

import com.netwatch.incident.enums.IncidentSeverity;
import com.netwatch.trigger.entity.MetricTrigger.Definition;
import com.netwatch.trigger.enums.TriggerOperator;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record TriggerRequest(

        @NotNull
        @Positive
        Long deviceId,

        @Positive
        Long interfaceId,

        @NotBlank
        @Size(max = 255)
        String name,

        @Size(max = 2000)
        String description,

        @NotBlank
        @Size(max = 100)
        String metricName,

        @NotNull
        TriggerOperator comparisonOperator,

        @NotNull
        @Digits(integer = 24, fraction = 6)
        BigDecimal thresholdValue,

        @NotNull
        @Digits(integer = 24, fraction = 6)
        BigDecimal recoveryValue,

        @NotNull
        IncidentSeverity severity,

        @NotNull
        @Min(1)
        @Max(1000)
        Integer requiredSamples,

        @NotNull
        @Min(1)
        @Max(1000)
        Integer recoverySamples,

        @NotNull
        Boolean enabled

) {

    public Definition toDefinition() {

        return new Definition(
                deviceId,
                interfaceId,
                name,
                description,
                metricName,
                comparisonOperator,
                thresholdValue,
                recoveryValue,
                severity,
                requiredSamples,
                recoverySamples,
                enabled
        );
    }
}
