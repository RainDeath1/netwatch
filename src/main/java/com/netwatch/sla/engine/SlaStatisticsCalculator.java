
package com.netwatch.sla.engine;

import com.netwatch.sla.model.OutageInterval;
import com.netwatch.sla.model.SlaCoverage;
import com.netwatch.sla.model.SlaReliability;
import com.netwatch.sla.model.SlaTargetResult;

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
public class SlaStatisticsCalculator {

    private static final BigDecimal HUNDRED =
            BigDecimal.valueOf(100);

    private static final int SCALE = 4;

    public SlaReliability calculateReliability(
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

        List<OutageInterval> relevant = outages.stream()

                .filter(outage ->
                        outage.openedAt().isBefore(periodEnd)
                )

                .filter(outage ->
                        outage.isOpen()
                                || outage.resolvedAt()
                                .isAfter(periodStart)
                )

                .filter(outage ->
                        outage.isOpen()
                                || outage.resolvedAt()
                                .isAfter(outage.openedAt())
                )

                .sorted(
                        Comparator.comparing(
                                OutageInterval::openedAt
                        )
                )

                .toList();

        List<OutageInterval> merged =
                mergeOutages(relevant);

        Duration repairDuration = Duration.ZERO;

        Duration operatingDuration = Duration.ZERO;

        int completedOutages = 0;

        int completedOperatingIntervals = 0;

        for (int i = 0; i < merged.size(); i++) {

            OutageInterval current = merged.get(i);

            if (!current.isOpen()

                    && !current.openedAt()
                    .isBefore(periodStart)

                    && !current.resolvedAt()
                    .isAfter(periodEnd)) {

                repairDuration = repairDuration.plus(
                        Duration.between(
                                current.openedAt(),
                                current.resolvedAt()
                        )
                );

                completedOutages++;
            }

            if (i == 0) {

                continue;
            }

            OutageInterval previous =
                    merged.get(i - 1);

            if (previous.isOpen()) {

                continue;
            }

            Instant operatingStart =
                    previous.resolvedAt();

            Instant operatingEnd =
                    current.openedAt();

            if (!operatingStart.isBefore(periodStart)

                    && !operatingEnd.isAfter(periodEnd)

                    && operatingEnd.isAfter(operatingStart)) {

                operatingDuration = operatingDuration.plus(
                        Duration.between(
                                operatingStart,
                                operatingEnd
                        )
                );

                completedOperatingIntervals++;
            }
        }

        return new SlaReliability(

                completedOutages,

                completedOperatingIntervals,

                average(
                        repairDuration,
                        completedOutages
                ),

                average(
                        operatingDuration,
                        completedOperatingIntervals
                )
        );
    }

    public SlaTargetResult calculateTarget(
            SlaCoverage coverage,
            BigDecimal targetPercent) {

        Objects.requireNonNull(coverage);
        Objects.requireNonNull(targetPercent);

        if (targetPercent.signum() <= 0

                || targetPercent.compareTo(HUNDRED) > 0) {

            throw new IllegalArgumentException(
                    "SLA target must be greater than 0 "
                            + "and less than or equal to 100"
            );
        }

        BigDecimal total =
                toSeconds(coverage.totalDuration());

        if (total.signum() <= 0) {

            throw new IllegalArgumentException(
                    "Invalid SLA reporting duration"
            );
        }

        BigDecimal uptime =
                toSeconds(coverage.uptime());

        BigDecimal downtime =
                toSeconds(coverage.downtime());

        BigDecimal maximumUptime =
                total.subtract(downtime);

        BigDecimal minimumAvailability =
                percent(uptime, total);

        BigDecimal maximumAvailability =
                percent(maximumUptime, total);

        BigDecimal allowedDowntime = total

                .multiply(
                        HUNDRED.subtract(targetPercent)
                )

                .divide(HUNDRED);

        BigDecimal remainingDowntime =
                allowedDowntime.subtract(downtime);

        SlaTargetResult.Status status;

        BigDecimal requiredAvailability =
                total.multiply(targetPercent);

        if (uptime.multiply(HUNDRED)
                .compareTo(requiredAvailability) >= 0) {

            status = SlaTargetResult.Status.MET;

        } else if (maximumUptime.multiply(HUNDRED)
                .compareTo(requiredAvailability) < 0) {

            status = SlaTargetResult.Status.BREACHED;

        } else {

            status =
                    SlaTargetResult.Status.INSUFFICIENT_DATA;
        }

        return new SlaTargetResult(

                targetPercent,

                minimumAvailability,

                maximumAvailability,

                allowedDowntime.setScale(
                        SCALE,
                        RoundingMode.HALF_UP
                ),

                remainingDowntime.setScale(
                        SCALE,
                        RoundingMode.HALF_UP
                ),

                status
        );
    }

    private List<OutageInterval> mergeOutages(
            List<OutageInterval> outages) {

        List<OutageInterval> result =
                new ArrayList<>();

        for (OutageInterval current : outages) {

            if (result.isEmpty()) {

                result.add(current);

                continue;
            }

            OutageInterval previous =
                    result.getLast();

            if (previous.isOpen()) {

                continue;
            }

            if (current.openedAt()
                    .isAfter(previous.resolvedAt())) {

                result.add(current);

                continue;
            }

            Instant mergedEnd;

            if (current.isOpen()) {

                mergedEnd = null;

            } else {

                mergedEnd = current.resolvedAt()
                        .isAfter(previous.resolvedAt())

                        ? current.resolvedAt()

                        : previous.resolvedAt();
            }

            result.set(

                    result.size() - 1,

                    new OutageInterval(
                            previous.openedAt(),
                            mergedEnd
                    )
            );
        }

        return result;
    }

    private BigDecimal average(
            Duration duration,
            int count) {

        if (count == 0) {

            return null;
        }

        return toSeconds(duration)

                .divide(
                        BigDecimal.valueOf(count),
                        SCALE,
                        RoundingMode.HALF_UP
                );
    }

    private BigDecimal percent(
            BigDecimal value,
            BigDecimal total) {

        return value.multiply(HUNDRED)

                .divide(
                        total,
                        SCALE,
                        RoundingMode.HALF_UP
                );
    }

    private BigDecimal toSeconds(
            Duration duration) {

        return BigDecimal.valueOf(
                        duration.getSeconds()
                )

                .add(
                        BigDecimal.valueOf(
                                duration.getNano(),
                                9
                        )
                );
    }
}
