
package com.netwatch.sla.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

public record SlaCoverage(

        Instant periodStart,

        Instant periodEnd,

        Duration totalDuration,

        Duration uptime,

        Duration downtime,

        Duration unknownDuration,

        Duration noDataDuration,

        Duration knownDuration,

        BigDecimal availabilityPercent,

        BigDecimal unavailabilityPercent,

        BigDecimal coveragePercent

) { }
