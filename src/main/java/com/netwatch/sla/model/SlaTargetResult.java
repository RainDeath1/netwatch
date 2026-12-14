
package com.netwatch.sla.model;

import java.math.BigDecimal;

public record SlaTargetResult(

        BigDecimal targetPercent,

        BigDecimal minimumAvailabilityPercent,

        BigDecimal maximumAvailabilityPercent,

        BigDecimal allowedDowntimeSeconds,

        BigDecimal remainingDowntimeSeconds,

        Status status

) {

    public enum Status {

        MET,

        BREACHED,

        INSUFFICIENT_DATA
    }
}
