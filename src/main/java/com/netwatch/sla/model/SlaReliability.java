
package com.netwatch.sla.model;

import java.math.BigDecimal;

public record SlaReliability(

        int completedOutageCount,

        int completedOperatingIntervalCount,

        BigDecimal mttrSeconds,

        BigDecimal mtbfSeconds

) {
}
