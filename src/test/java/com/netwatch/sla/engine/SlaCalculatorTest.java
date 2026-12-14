
package com.netwatch.sla.engine;

import com.netwatch.sla.model.OutageInterval;
import com.netwatch.sla.model.SlaCalculation;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SlaCalculatorTest {

    private final SlaCalculator calculator =
            new SlaCalculator();

    private final Instant start =
            Instant.parse("2026-12-01T00:00:00Z");

    private final Instant end =
            start.plusSeconds(3600);

    @Test
    void shouldCalculateFullAvailability() {

        SlaCalculation result =
                calculator.calculate(
                        start,
                        end,
                        List.of()
                );

        assertEquals(
                new BigDecimal("100.0000"),
                result.availabilityPercent()
        );

        assertEquals(
                Duration.ZERO,
                result.downtime()
        );

        assertEquals(
                Duration.ofHours(1),
                result.uptime()
        );

        assertEquals(0, result.outageCount());
    }

    @Test
    void shouldCalculateSingleOutage() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(600, 1500)
                        )
                );

        assertEquals(
                Duration.ofMinutes(15),
                result.downtime()
        );

        assertEquals(
                Duration.ofMinutes(45),
                result.uptime()
        );

        assertEquals(
                new BigDecimal("75.0000"),
                result.availabilityPercent()
        );

        assertEquals(
                new BigDecimal("25.0000"),
                result.unavailabilityPercent()
        );

        assertEquals(1, result.outageCount());
    }

    @Test
    void shouldMergeOverlappingOutages() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(1200, 2400),
                                outage(600, 1800)
                        )
                );

        assertEquals(
                Duration.ofMinutes(30),
                result.downtime()
        );

        assertEquals(
                new BigDecimal("50.0000"),
                result.availabilityPercent()
        );

        assertEquals(1, result.outageCount());
    }

    @Test
    void shouldMergeAdjacentOutages() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(0, 600),
                                outage(600, 1200)
                        )
                );

        assertEquals(
                Duration.ofMinutes(20),
                result.downtime()
        );

        assertEquals(1, result.outageCount());
    }

    @Test
    void shouldKeepSeparateOutages() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(0, 300),
                                outage(900, 1200)
                        )
                );

        assertEquals(
                Duration.ofMinutes(10),
                result.downtime()
        );

        assertEquals(
                new BigDecimal("83.3333"),
                result.availabilityPercent()
        );

        assertEquals(2, result.outageCount());
    }

    @Test
    void shouldClipOutageToPeriodStart() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(-600, 600)
                        )
                );

        assertEquals(
                Duration.ofMinutes(10),
                result.downtime()
        );
    }

    @Test
    void shouldClipOutageToPeriodEnd() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(3000, 4200)
                        )
                );

        assertEquals(
                Duration.ofMinutes(10),
                result.downtime()
        );
    }

    @Test
    void shouldHandleOpenOutage() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                new OutageInterval(
                                        start.plusSeconds(1800),
                                        null
                                )
                        )
                );

        assertEquals(
                Duration.ofMinutes(30),
                result.downtime()
        );

        assertEquals(
                new BigDecimal("50.0000"),
                result.availabilityPercent()
        );
    }

    @Test
    void shouldIgnoreOutagesOutsidePeriod() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(-1200, -600),
                                outage(-600, 0),
                                outage(3600, 4200),
                                outage(4200, 4800)
                        )
                );

        assertEquals(
                Duration.ZERO,
                result.downtime()
        );

        assertEquals(0, result.outageCount());

        assertEquals(
                new BigDecimal("100.0000"),
                result.availabilityPercent()
        );
    }

    @Test
    void shouldCalculateCompleteDowntime() {

        SlaCalculation result =
                calculator.calculate(

                        start,
                        end,

                        List.of(
                                outage(-600, 4200)
                        )
                );

        assertEquals(
                Duration.ofHours(1),
                result.downtime()
        );

        assertEquals(
                Duration.ZERO,
                result.uptime()
        );

        assertEquals(
                new BigDecimal("0.0000"),
                result.availabilityPercent()
        );

        assertEquals(
                new BigDecimal("100.0000"),
                result.unavailabilityPercent()
        );
    }

    @Test
    void shouldRejectInvalidReportingPeriod() {

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculate(
                        end,
                        start,
                        List.of()
                )
        );

        assertThrows(
                IllegalArgumentException.class,

                () -> calculator.calculate(
                        start,
                        start,
                        List.of()
                )
        );
    }

    @Test
    void shouldRejectInvalidOutageInterval() {

        assertThrows(
                IllegalArgumentException.class,

                () -> outage(600, 300)
        );
    }

    @Test
    void shouldPreserveSubsecondPrecision() {

        SlaCalculation result =
                calculator.calculate(

                        start,

                        start.plusSeconds(1),

                        List.of(
                                new OutageInterval(
                                        start,
                                        start.plusMillis(250)
                                )
                        )
                );

        assertEquals(
                Duration.ofMillis(250),
                result.downtime()
        );

        assertEquals(
                new BigDecimal("75.0000"),
                result.availabilityPercent()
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
}
