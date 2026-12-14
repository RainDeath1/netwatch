
package com.netwatch.topology.engine;

import com.netwatch.topology.enums.LinkStatus;
import com.netwatch.topology.model.TopologyLink;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

@Component
public class LinkStatusEvaluator {

    private final Duration maxInterfaceAge;

    public LinkStatusEvaluator(

            @Value(
                    "${netwatch.topology.max-interface-age-seconds:300}"
            )
            long maxInterfaceAgeSeconds) {

        if (maxInterfaceAgeSeconds <= 0) {

            throw new IllegalArgumentException(
                    "Maximum interface age must be positive"
            );
        }

        this.maxInterfaceAge =
                Duration.ofSeconds(maxInterfaceAgeSeconds);
    }

    public LinkStatus evaluate(
            TopologyLink link,
            Instant now) {

        Objects.requireNonNull(link);
        Objects.requireNonNull(now);

        if (!link.sourceDeviceEnabled()
                || !link.targetDeviceEnabled()) {

            return LinkStatus.DISABLED;
        }

        LinkStatus source = evaluateInterface(

                link.sourceAdminStatus(),

                link.sourceOperStatus(),

                link.sourceLastPolledAt(),

                now
        );

        LinkStatus target = evaluateInterface(

                link.targetAdminStatus(),

                link.targetOperStatus(),

                link.targetLastPolledAt(),

                now
        );

        if (source == LinkStatus.DISABLED
                || target == LinkStatus.DISABLED) {

            return LinkStatus.DISABLED;
        }

        if (source == LinkStatus.DOWN
                || target == LinkStatus.DOWN) {

            return LinkStatus.DOWN;
        }

        if (source == LinkStatus.UP
                && target == LinkStatus.UP) {

            return LinkStatus.UP;
        }

        return LinkStatus.UNKNOWN;
    }

    private LinkStatus evaluateInterface(
            String adminStatus,
            String operStatus,
            Instant lastPolledAt,
            Instant now) {

        if (!isFresh(lastPolledAt, now)) {

            return LinkStatus.UNKNOWN;
        }

        if ("DOWN".equals(adminStatus)) {

            return LinkStatus.DISABLED;
        }

        if (!"UP".equals(adminStatus)) {

            return LinkStatus.UNKNOWN;
        }

        if (operStatus == null) {

            return LinkStatus.UNKNOWN;
        }

        return switch (operStatus) {

            case "UP" ->
                    LinkStatus.UP;

            case "DOWN",
                    "LOWER_LAYER_DOWN",
                    "NOT_PRESENT" ->
                    LinkStatus.DOWN;

            default ->
                    LinkStatus.UNKNOWN;
        };
    }

    private boolean isFresh(
            Instant lastPolledAt,
            Instant now) {

        if (lastPolledAt == null
                || lastPolledAt.isAfter(now)) {

            return false;
        }

        Duration age = Duration.between(
                lastPolledAt,
                now
        );

        return age.compareTo(maxInterfaceAge) <= 0;
    }
}
