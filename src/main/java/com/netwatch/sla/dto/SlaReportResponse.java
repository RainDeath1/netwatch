
package com.netwatch.sla.dto;

import com.netwatch.sla.model.SlaReliability;
import com.netwatch.sla.model.SlaTargetResult;

import java.math.BigDecimal;
import java.time.Instant;

public record SlaReportResponse(

        Long checkId,

        Long deviceId,

        String checkName,

        String checkType,

        boolean enabled,

        Instant periodStart,

        Instant periodEnd,

        int intervalSeconds,

        long maxSampleAgeSeconds,

        Coverage coverage,

        IncidentSummary incidents,

        SlaReliability reliability,

        SlaTargetResult target

) {

    public record Coverage(

            BigDecimal totalSeconds,

            BigDecimal uptimeSeconds,

            BigDecimal downtimeSeconds,

            BigDecimal unknownSeconds,

            BigDecimal noDataSeconds,

            BigDecimal knownSeconds,

            BigDecimal availabilityPercent,

            BigDecimal unavailabilityPercent,

            BigDecimal coveragePercent

    ) {
    }

    public record IncidentSummary(

            int outageCount,

            BigDecimal recordedDowntimeSeconds

    ) {
    }
}
