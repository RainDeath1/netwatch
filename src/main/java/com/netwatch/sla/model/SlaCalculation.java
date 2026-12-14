
package com.netwatch.sla.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

public record SlaCalculation(

        Instant periodStart,

        Instant periodEnd,

        Duration totalDuration,

        Duration uptime,

        Duration downtime,

        BigDecimal availabilityPercent,

        BigDecimal unavailabilityPercent,

        int outageCount

) {
}
