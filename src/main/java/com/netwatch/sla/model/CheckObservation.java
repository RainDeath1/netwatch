
package com.netwatch.sla.model;

import com.netwatch.monitoring.enums.CheckStatus;

import java.time.Instant;
import java.util.Objects;

public record CheckObservation(

        long id,

        Instant checkedAt,

        CheckStatus status

) {

    public CheckObservation {

        Objects.requireNonNull(checkedAt);
        Objects.requireNonNull(status);
    }
}
