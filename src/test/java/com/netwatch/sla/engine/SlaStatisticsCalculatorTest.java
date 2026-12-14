
package com.netwatch.sla.engine;

import com.netwatch.sla.model.OutageInterval;
import com.netwatch.sla.model.SlaCoverage;
import com.netwatch.sla.model.SlaReliability;
import com.netwatch.sla.model.SlaTargetResult;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SlaStatisticsCalculatorTest {

    private final SlaStatisticsCalculator calculator =
            new SlaStatisticsCalculator();

    private final Instant start =
            Instant.parse("2026-12-01T00:00:00Z");

    private final Instant end =
            start.plusSeconds(1000);

    @Test
    void shouldReturnNullWithoutOutages() {

        SlaReliability result = reliability();

        assertEquals(
                0,
                result.completedOutageCount()
        );

        assertEquals(
                0,
                result.completedOperatingIntervalCount()
        );

        assertNull(result.mttrSeconds());

        assertNull(result.mtbfSeconds());
    }

    @Test
    void shouldCalculateMttrAndMtbf() {

        SlaReliability result = reliability(
                outage(100, 200),
                outage(500, 700)
        );

        assertEquals(
                2,
                result.completedOutageCount()
        );

        assertEquals(
                1,
                result.completedOperatingIntervalCount()
        );

        assertEquals(
                new BigDecimal("150.0000"),
                result.mttrSeconds()
        );

        assertEquals(
                new BigDecimal("300.0000"),
                result.mtbfSeconds()
        );
    }

    @Test
    void shouldMergeOverlappingOutages() {

        SlaReliability result = reliability(
                outage(100, 300),
                outage(200, 400),
                outage(500, 600)
        );

        assertEquals(
                2,
                result.completedOutageCount()
        );

        assertEquals(
                new BigDecimal("200.0000"),
                result.mttrSeconds()
        );

        assertEquals(
                new BigDecimal("100.0000"),
                result.mtbfSeconds()
        );
    }

    @Test
    void shouldExcludeOpenOutageFromMttr() {

        SlaReliability result = reliability(
                outage(100, 200),

                new OutageInterval(
                        start.plusSeconds(500),
                        null
                )
        );

        assertEquals(
                1,
                result.completedOutageCount()
        );

        assertEquals(
                new BigDecimal("100.0000"),
                result.mttrSeconds()
        );

        assertEquals(
                new BigDecimal("300.0000"),
                result.mtbfSeconds()
        );
    }

    @Test
    void shouldExcludeIncompleteRepairsAtBoundaries() {

        SlaReliability result = reliability(
                outage(-100, 100),
                outage(200, 300),
                outage(900, 1100)
        );

        assertEquals(
                1,
                result.completedOutageCount()
        );

        assertEquals(
                2,
                result.completedOperatingIntervalCount()
        );

        assertEquals(
                new BigDecimal("100.0000"),
                result.mttrSeconds()
        );

        assertEquals(
                new BigDecimal("350.0000"),
                result.mtbfSeconds()
        );
    }

    @Test
    void shouldRejectInvalidReportingPeriod() {

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculateReliability(
                        end,
                        start,
                        List.of()
                )
        );
    }

    @Test
    void shouldMeetSlaAtExactThreshold() {

        SlaTargetResult result =
                calculator.calculateTarget(

                        coverage(990, 10, 0, 0),

                        new BigDecimal("99")
                );

        assertEquals(
                SlaTargetResult.Status.MET,
                result.status()
        );

        assertEquals(
                new BigDecimal("10.0000"),
                result.allowedDowntimeSeconds()
        );

        assertEquals(
                new BigDecimal("0.0000"),
                result.remainingDowntimeSeconds()
        );

        assertEquals(
                new BigDecimal("99.0000"),
                result.minimumAvailabilityPercent()
        );
    }

    @Test
    void shouldDetectBreachedSla() {

        SlaTargetResult result =
                calculator.calculateTarget(

                        coverage(950, 20, 10, 20),

                        new BigDecimal("99")
                );

        assertEquals(
                SlaTargetResult.Status.BREACHED,
                result.status()
        );

        assertEquals(
                new BigDecimal("98.0000"),
                result.maximumAvailabilityPercent()
        );

        assertEquals(
                new BigDecimal("-10.0000"),
                result.remainingDowntimeSeconds()
        );
    }

    @Test
    void shouldReturnInsufficientData() {

        SlaTargetResult result =
                calculator.calculateTarget(

                        coverage(900, 10, 30, 60),

                        new BigDecimal("99")
                );

        assertEquals(
                SlaTargetResult.Status.INSUFFICIENT_DATA,
                result.status()
        );

        assertEquals(
                new BigDecimal("90.0000"),
                result.minimumAvailabilityPercent()
        );

        assertEquals(
                new BigDecimal("99.0000"),
                result.maximumAvailabilityPercent()
        );
    }

    @Test
    void shouldHandleCompleteAbsenceOfMonitoringData() {

        SlaTargetResult result =
                calculator.calculateTarget(

                        coverage(0, 0, 0, 1000),

                        new BigDecimal("99.9")
                );

        assertEquals(
                SlaTargetResult.Status.INSUFFICIENT_DATA,
                result.status()
        );

        assertEquals(
                new BigDecimal("0.0000"),
                result.minimumAvailabilityPercent()
        );

        assertEquals(
                new BigDecimal("100.0000"),
                result.maximumAvailabilityPercent()
        );
    }

    @Test
    void shouldMeetSlaDespiteSmallMonitoringGap() {

        SlaTargetResult result =
                calculator.calculateTarget(

                        coverage(995, 0, 0, 5),

                        new BigDecimal("99")
                );

        assertEquals(
                SlaTargetResult.Status.MET,
                result.status()
        );

        assertEquals(
                new BigDecimal("99.5000"),
                result.minimumAvailabilityPercent()
        );
    }

    @Test
    void shouldRejectInvalidSlaTarget() {

        SlaCoverage coverage =
                coverage(1000, 0, 0, 0);

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculateTarget(
                        coverage,
                        BigDecimal.ZERO
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculateTarget(
                        coverage,
                        new BigDecimal("-1")
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculateTarget(
                        coverage,
                        new BigDecimal("101")
                )
        );
    }

    private SlaReliability reliability(
            OutageInterval... outages) {

        return calculator.calculateReliability(
                start,
                end,
                List.of(outages)
        );
    }

    private OutageInterval outage(
            long startSeconds,
            long endSeconds) {

        return new OutageInterval(
                start.plusSeconds(startSeconds),
                start.plusSeconds(endSeconds)
        );
    }

    private SlaCoverage coverage(
            long uptime,
            long downtime,
            long unknown,
            long noData) {

        long total =
                uptime + downtime + unknown + noData;

        long known =
                uptime + downtime;

        BigDecimal availability = known == 0

                ? null

                : percentage(uptime, known);

        BigDecimal unavailability = known == 0

                ? null

                : percentage(downtime, known);

        return new SlaCoverage(

                start,

                start.plusSeconds(total),

                Duration.ofSeconds(total),

                Duration.ofSeconds(uptime),

                Duration.ofSeconds(downtime),

                Duration.ofSeconds(unknown),

                Duration.ofSeconds(noData),

                Duration.ofSeconds(known),

                availability,

                unavailability,

                percentage(known, total)
        );
    }

    private BigDecimal percentage(
            long value,
            long total) {

        return BigDecimal.valueOf(value)

                .multiply(BigDecimal.valueOf(100))

                .divide(
                        BigDecimal.valueOf(total),
                        4,
                        java.math.RoundingMode.HALF_UP
                );
    }
}
