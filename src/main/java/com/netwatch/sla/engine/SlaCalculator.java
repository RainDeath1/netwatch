
package com.netwatch.sla.engine;

import com.netwatch.sla.model.OutageInterval;
import com.netwatch.sla.model.SlaCalculation;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.Duration;
import java.time.Instant;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Component
public class SlaCalculator {

    private static final BigDecimal HUNDRED =
            BigDecimal.valueOf(100);

    private static final int SCALE = 4;

    public SlaCalculation calculate(

            Instant periodStart,

            Instant periodEnd,

            List<OutageInterval> outages) {

        Objects.requireNonNull(periodStart);
        Objects.requireNonNull(periodEnd);
        Objects.requireNonNull(outages);

        if (!periodEnd.isAfter(periodStart)) {

            throw new IllegalArgumentException(
                    "Invalid SLA reporting period"
            );
        }

        Duration totalDuration =
                Duration.between(
                        periodStart,
                        periodEnd
                );

        List<OutageInterval> clipped =
                new ArrayList<>();

        for (OutageInterval outage : outages) {

            Instant start = max(
                    outage.openedAt(),
                    periodStart
            );

            Instant end = outage.isOpen()

                    ? periodEnd

                    : min(
                    outage.resolvedAt(),
                    periodEnd
            );

            if (end.isAfter(start)) {

                clipped.add(
                        new OutageInterval(
                                start,
                                end
                        )
                );
            }
        }

        clipped.sort(
                Comparator.comparing(
                        OutageInterval::openedAt
                )
        );

        List<OutageInterval> merged =
                mergeIntervals(clipped);

        Duration downtime = Duration.ZERO;

        for (OutageInterval outage : merged) {

            downtime = downtime.plus(
                    Duration.between(
                            outage.openedAt(),
                            outage.resolvedAt()
                    )
            );
        }

        Duration uptime =
                totalDuration.minus(downtime);

        BigDecimal availability =
                toSeconds(uptime)

                        .multiply(HUNDRED)

                        .divide(
                                toSeconds(totalDuration),
                                SCALE,
                                RoundingMode.HALF_UP
                        );

        BigDecimal unavailability =
                HUNDRED.subtract(availability)

                        .setScale(
                                SCALE,
                                RoundingMode.HALF_UP
                        );

        return new SlaCalculation(

                periodStart,

                periodEnd,

                totalDuration,

                uptime,

                downtime,

                availability,

                unavailability,

                merged.size()
        );
    }

    private List<OutageInterval> mergeIntervals(
            List<OutageInterval> intervals) {

        List<OutageInterval> result =
                new ArrayList<>();

        for (OutageInterval current : intervals) {

            if (result.isEmpty()) {

                result.add(current);

                continue;
            }

            OutageInterval previous =
                    result.getLast();

            if (!current.openedAt()
                    .isAfter(previous.resolvedAt())) {

                Instant mergedEnd = max(
                        previous.resolvedAt(),
                        current.resolvedAt()
                );

                result.set(
                        result.size() - 1,

                        new OutageInterval(
                                previous.openedAt(),
                                mergedEnd
                        )
                );

            } else {

                result.add(current);
            }
        }

        return result;
    }

    private BigDecimal toSeconds(
            Duration duration) {

        return BigDecimal
                .valueOf(duration.getSeconds())

                .add(
                        BigDecimal.valueOf(
                                duration.getNano(),
                                9
                        )
                );
    }

    private Instant min(
            Instant first,
            Instant second) {

        return first.isBefore(second)
                ? first
                : second;
    }

    private Instant max(
            Instant first,
            Instant second) {

        return first.isAfter(second)
                ? first
                : second;
    }
}
