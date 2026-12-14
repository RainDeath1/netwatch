
package com.netwatch.sla.model;

import java.time.Instant;
import java.util.Objects;

public record OutageInterval(

        Instant openedAt,

        Instant resolvedAt

) {

    public OutageInterval {

        Objects.requireNonNull(
                openedAt,
                "Outage start is required"
        );

        if (resolvedAt != null
                && resolvedAt.isBefore(openedAt)) {

            throw new IllegalArgumentException(
                    "Outage end cannot precede start"
            );
        }
    }

    public boolean isOpen() {

        return resolvedAt == null;
    }
}
