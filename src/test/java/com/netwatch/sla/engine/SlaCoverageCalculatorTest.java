
package com.netwatch.sla.engine;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.sla.model.CheckObservation;
import com.netwatch.sla.model.SlaCoverage;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SlaCoverageCalculatorTest {

    private final SlaCoverageCalculator calculator =
            new SlaCoverageCalculator();

    private final Instant start =
            Instant.parse("2026-12-01T00:00:00Z");

    private final Instant end =
            start.plusSeconds(600);

    private final Duration maxAge =
            Duration.ofSeconds(120);

    @Test
    void shouldCalculateFullAvailability() {

        SlaCoverage result = calculate(
                observation(1, 0, CheckStatus.UP),
                observation(2, 120, CheckStatus.UP),
                observation(3, 240, CheckStatus.UP),
                observation(4, 360, CheckStatus.UP),
                observation(5, 480, CheckStatus.UP)
        );

        assertEquals(
                Duration.ofSeconds(600),
                result.uptime()
        );

        assertEquals(
                Duration.ZERO,
                result.downtime()
        );

        assertEquals(
                Duration.ZERO,
                result.noDataDuration()
        );

        assertEquals(
                new BigDecimal("100.0000"),
                result.availabilityPercent()
        );

        assertEquals(
                new BigDecimal("100.0000"),
                result.coveragePercent()
        );
    }

    @Test
    void shouldCalculateMixedStates() {

        SlaCoverage result = calculate(
                observation(1, 0, CheckStatus.UP),
                observation(2, 120, CheckStatus.DOWN),
                observation(3, 240, CheckStatus.UNKNOWN),
                observation(4, 360, CheckStatus.UP)
        );

        assertEquals(
                Duration.ofSeconds(240),
                result.uptime()
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.downtime()
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.unknownDuration()
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.noDataDuration()
        );

        assertEquals(
                Duration.ofSeconds(360),
                result.knownDuration()
        );

        assertEquals(
                new BigDecimal("66.6667"),
                result.availabilityPercent()
        );

        assertEquals(
                new BigDecimal("33.3333"),
                result.unavailabilityPercent()
        );

        assertEquals(
                new BigDecimal("60.0000"),
                result.coveragePercent()
        );
    }

    @Test
    void shouldHandleMissingObservations() {

        SlaCoverage result = calculate();

        assertNull(result.availabilityPercent());

        assertNull(result.unavailabilityPercent());

        assertEquals(
                Duration.ofSeconds(600),
                result.noDataDuration()
        );

        assertEquals(
                new BigDecimal("0.0000"),
                result.coveragePercent()
        );
    }

    @Test
    void shouldExcludeUnknownFromAvailability() {

        SlaCoverage result = calculate(
                observation(1, 0, CheckStatus.UNKNOWN)
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.unknownDuration()
        );

        assertEquals(
                Duration.ofSeconds(480),
                result.noDataDuration()
        );

        assertEquals(
                Duration.ZERO,
                result.knownDuration()
        );

        assertNull(result.availabilityPercent());
    }

    @Test
    void shouldIgnoreExpiredObservation() {

        SlaCoverage result = calculate(
                observation(1, -120, CheckStatus.UP)
        );

        assertEquals(
                Duration.ZERO,
                result.uptime()
        );

        assertEquals(
                Duration.ofSeconds(600),
                result.noDataDuration()
        );
    }

    @Test
    void shouldUseObservationBeforePeriodStart() {

        SlaCoverage result = calculate(
                observation(1, -60, CheckStatus.UP)
        );

        assertEquals(
                Duration.ofSeconds(60),
                result.uptime()
        );

        assertEquals(
                Duration.ofSeconds(540),
                result.noDataDuration()
        );

        assertEquals(
                new BigDecimal("10.0000"),
                result.coveragePercent()
        );
    }

    @Test
    void shouldLimitObservationLifetime() {

        SlaCoverage result = calculate(
                observation(1, 0, CheckStatus.DOWN)
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.downtime()
        );

        assertEquals(
                Duration.ofSeconds(480),
                result.noDataDuration()
        );

        assertEquals(
                new BigDecimal("0.0000"),
                result.availabilityPercent()
        );
    }

    @Test
    void shouldHandleMissingDataAtPeriodStart() {

        SlaCoverage result = calculate(
                observation(1, 480, CheckStatus.UP)
        );

        assertEquals(
                Duration.ofSeconds(480),
                result.noDataDuration()
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.uptime()
        );
    }

    @Test
    void shouldIgnoreObservationsAfterPeriod() {

        SlaCoverage result = calculate(
                observation(1, 600, CheckStatus.UP),
                observation(2, 720, CheckStatus.DOWN)
        );

        assertEquals(
                Duration.ofSeconds(600),
                result.noDataDuration()
        );

        assertNull(result.availabilityPercent());
    }

    @Test
    void shouldUseLatestIdForSameTimestamp() {

        SlaCoverage result = calculate(
                observation(2, 0, CheckStatus.DOWN),
                observation(1, 0, CheckStatus.UP)
        );

        assertEquals(
                Duration.ZERO,
                result.uptime()
        );

        assertEquals(
                Duration.ofSeconds(120),
                result.downtime()
        );
    }

    @Test
    void shouldSortObservationsAndAvoidDoubleCounting() {

        SlaCoverage result = calculate(
                observation(3, 120, CheckStatus.UP),
                observation(1, 0, CheckStatus.UP),
                observation(2, 60, CheckStatus.DOWN)
        );

        assertEquals(
                Duration.ofSeconds(180),
                result.uptime()
        );

        assertEquals(
                Duration.ofSeconds(60),
                result.downtime()
        );

        assertEquals(
                Duration.ofSeconds(360),
                result.noDataDuration()
        );

        assertEquals(
                new BigDecimal("75.0000"),
                result.availabilityPercent()
        );

        assertEquals(
                result.totalDuration(),

                result.uptime()
                        .plus(result.downtime())
                        .plus(result.unknownDuration())
                        .plus(result.noDataDuration())
        );
    }

    @Test
    void shouldRejectInvalidParameters() {

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculate(
                        end,
                        start,
                        maxAge,
                        List.of()
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculate(
                        start,
                        end,
                        Duration.ZERO,
                        List.of()
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculate(
                        start,
                        end,
                        Duration.ofSeconds(-1),
                        List.of()
                )
        );
    }

    private SlaCoverage calculate(
            CheckObservation... observations) {

        return calculator.calculate(
                start,
                end,
                maxAge,
                List.of(observations)
        );
    }

    private CheckObservation observation(

            long id,

            long seconds,

            CheckStatus status) {

        return new CheckObservation(
                id,
                start.plusSeconds(seconds),
                status
        );
    }
}
