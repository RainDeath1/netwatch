
package com.netwatch.snmp.service;

import com.netwatch.snmp.service.TrafficMetricService;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class TrafficMetricServiceTest {

    private static final Instant START =
            Instant.parse("2026-12-08T10:00:00Z");

    @Test
    void shouldCalculateTrafficRate() {

        BigDecimal result = TrafficMetricService.calculateRate(
                new BigDecimal("107016"),
                new BigDecimal("157016"),
                START,
                START.plusSeconds(10)
        ).orElseThrow();

        assertEquals(
                new BigDecimal("40000.000000"),
                result
        );
    }

    @Test
    void shouldCalculateZeroTraffic() {

        BigDecimal result = TrafficMetricService.calculateRate(
                new BigDecimal("1000"),
                new BigDecimal("1000"),
                START,
                START.plusSeconds(10)
        ).orElseThrow();

        assertEquals(
                new BigDecimal("0.000000"),
                result
        );
    }

    @Test
    void shouldCalculateRateForFractionalInterval() {

        BigDecimal result = TrafficMetricService.calculateRate(
                new BigDecimal("1000"),
                new BigDecimal("2000"),
                START,
                START.plusMillis(2500)
        ).orElseThrow();

        assertEquals(
                new BigDecimal("3200.000000"),
                result
        );
    }

    @Test
    void shouldRejectCounterReset() {

        assertTrue(
                TrafficMetricService.calculateRate(
                        new BigDecimal("50000"),
                        new BigDecimal("100"),
                        START,
                        START.plusSeconds(10)
                ).isEmpty()
        );
    }

    @Test
    void shouldRejectZeroTimeInterval() {

        assertTrue(
                TrafficMetricService.calculateRate(
                        new BigDecimal("1000"),
                        new BigDecimal("2000"),
                        START,
                        START
                ).isEmpty()
        );
    }
}
