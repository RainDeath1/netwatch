
package com.netwatch.monitoring.model;

import com.netwatch.monitoring.enums.CheckStatus;

import java.time.Instant;

public record CheckResult(

        Long id,
        Long checkId,
        CheckStatus status,
        Long responseTimeMs,
        String errorMessage,
        Instant checkedAt

) {
}
