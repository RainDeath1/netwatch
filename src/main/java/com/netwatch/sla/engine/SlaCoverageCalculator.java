
package com.netwatch.sla.engine;

import com.netwatch.sla.model.CheckObservation;
import com.netwatch.sla.model.SlaCoverage;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

import java.time.Duration;
import java.time.Instant;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Component
public class SlaCoverageCalculator {

    private static final BigDecimal HUNDRED =
            BigDecimal.valueOf(100);

    private static final int SCALE = 4;

    public SlaCoverage calculate(

            Instant periodStart,

            Instant periodEnd,

            Duration maxSampleAge,

            List<CheckObservation> observations) {

        Objects.requireNonNull(periodStart);
        Objects.requireNonNull(periodEnd);
        Objects.requireNonNull(maxSampleAge);
        Objects.requireNonNull(observations);

        if (!periodEnd.isAfter(periodStart)) {

            throw new IllegalArgumentException(
                    "Invalid SLA reporting period"
            );
        }

        if (maxSampleAge.isZero()
                || maxSampleAge.isNegative()) {

            throw new IllegalArgumentException(
                    "Maximum sample age must be positive"
            );
        }

        Duration totalDuration =
                Duration.between(
                        periodStart,
                        periodEnd
                );

        List<CheckObservation> sorted =
                observations.stream()

                        .sorted(
                                Comparator.comparing(
                                        CheckObservation::checkedAt
                                ).thenComparingLong(
                                        CheckObservation::id
                                )
                        )

                        .toList();

        Duration uptime = Duration.ZERO;

        Duration downtime = Duration.ZERO;

        Duration unknown = Duration.ZERO;

        for (int i = 0; i < sorted.size(); i++) {

            CheckObservation current = sorted.get(i);

            if (!current.checkedAt()
                    .isBefore(periodEnd)) {

                break;
            }

            Instant start = max(
                    current.checkedAt(),
                    periodStart
            );

            Instant expiresAt =
                    current.checkedAt()
                            .plus(maxSampleAge);

            Instant end = min(
                    expiresAt,
                    periodEnd
            );

            if (i + 1 < sorted.size()) {

                Instant nextSampleAt =
                        sorted.get(i + 1).checkedAt();

                end = min(
                        end,
                        nextSampleAt
                );
            }

            if (!end.isAfter(start)) {

                continue;
            }

            Duration duration =
                    Duration.between(start, end);

            switch (current.status()) {

                case UP ->
                        uptime = uptime.plus(duration);

                case DOWN ->
                        downtime = downtime.plus(duration);

                case UNKNOWN ->
                        unknown = unknown.plus(duration);
            }
        }

        Duration knownDuration =
                uptime.plus(downtime);

        Duration noDataDuration =
                totalDuration

                        .minus(knownDuration)

                        .minus(unknown);

        BigDecimal availability =
                percent(
                        uptime,
                        knownDuration
                );

        BigDecimal unavailability =
                availability == null

                        ? null

                        : HUNDRED.subtract(availability)
                        .setScale(
                                SCALE,
                                RoundingMode.HALF_UP
                        );

        BigDecimal coverage =
                percent(
                        knownDuration,
                        totalDuration
                );

        return new SlaCoverage(

                periodStart,

                periodEnd,

                totalDuration,

                uptime,

                downtime,

                unknown,

                noDataDuration,

                knownDuration,

                availability,

                unavailability,

                coverage
        );
    }

    private BigDecimal percent(

            Duration value,

            Duration total) {

        if (total.isZero()) {

            return null;
        }

        return toSeconds(value)

                .multiply(HUNDRED)

                .divide(
                        toSeconds(total),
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
