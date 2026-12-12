
package com.netwatch.snmp.metrics;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.snmp.entity.NetworkInterface;
import com.netwatch.snmp.service.NetworkInterfaceService;
import com.netwatch.snmp.service.TrafficMetricService;
import com.netwatch.snmp.service.TrafficMetricService.TrafficSample;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.snmp4j.smi.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnmpTrafficCollectorTest {

    private static final String UPTIME =
            "1.3.6.1.2.1.1.3.0";

    private static final String IN_OCTETS =
            "1.3.6.1.2.1.31.1.1.1.6";

    private static final String OUT_OCTETS =
            "1.3.6.1.2.1.31.1.1.1.10";

    private static final String DISCONTINUITY =
            "1.3.6.1.2.1.31.1.1.1.19";

    private static final String IN_ERRORS =
            "1.3.6.1.2.1.2.2.1.14";

    private static final String OUT_ERRORS =
            "1.3.6.1.2.1.2.2.1.20";

    private static final String IN_DISCARDS =
            "1.3.6.1.2.1.2.2.1.13";

    private static final String OUT_DISCARDS =
            "1.3.6.1.2.1.2.2.1.19";

    private final ProbeTarget target =
            new ProbeTarget(
                    "127.0.0.1",
                    1162,
                    null,
                    5000,
                    8L
            );

    private SnmpQueryClient client;

    private TrafficMetricService metricService;

    private SnmpTrafficCollector collector;

    @BeforeEach
    void setUp() throws Exception {

        client = mock(SnmpQueryClient.class);

        metricService =
                mock(TrafficMetricService.class);

        NetworkInterfaceService interfaceService =
                mock(NetworkInterfaceService.class);

        NetworkInterface networkInterface =
                mock(NetworkInterface.class);

        when(networkInterface.getId())
                .thenReturn(2L);

        when(networkInterface.getInterfaceIndex())
                .thenReturn(2);

        when(networkInterface.getSpeedBps())
                .thenReturn(1_000_000_000L);

        when(interfaceService.findByDeviceId(8L))
                .thenReturn(List.of(networkInterface));

        collector = new SnmpTrafficCollector(
                client,
                interfaceService,
                metricService
        );

        when(client.get(target, UPTIME))
                .thenReturn(
                        uptime(10000),
                        uptime(11000)
                );

        column(IN_OCTETS, new Counter64(150000));
        column(OUT_OCTETS, new Counter64(75000));
        column(DISCONTINUITY, new TimeTicks(0));

        column(IN_ERRORS, new Counter32(15));
        column(OUT_ERRORS, new Counter32(3));
        column(IN_DISCARDS, new Counter32(7));
        column(OUT_DISCARDS, new Counter32(2));
    }

    @Test
    void shouldCollectExtendedInterfaceMetrics()
            throws Exception {

        when(metricService.saveSamples(
                eq(8L),
                any(Instant.class),
                eq(11000L),
                anyList()
        )).thenReturn(12);

        var result = collector.collect(target);

        TrafficSample expected = new TrafficSample(
                2L,
                new BigDecimal("150000"),
                new BigDecimal("75000"),
                BigDecimal.ZERO,
                1_000_000_000L,
                new BigDecimal("15"),
                new BigDecimal("3"),
                new BigDecimal("7"),
                new BigDecimal("2")
        );

        verify(metricService).saveSamples(
                eq(8L),
                any(Instant.class),
                eq(11000L),
                eq(List.of(expected))
        );

        assertEquals(8L, result.deviceId());
        assertEquals(1, result.collectedInterfaces());
        assertEquals(12, result.savedMetrics());
    }

    @Test
    void shouldHandleMissingOptionalCounter()
            throws Exception {

        when(client.walk(target, IN_ERRORS))
                .thenReturn(List.of());

        collector.collect(target);

        TrafficSample expected = new TrafficSample(
                2L,
                new BigDecimal("150000"),
                new BigDecimal("75000"),
                BigDecimal.ZERO,
                1_000_000_000L,
                null,
                new BigDecimal("3"),
                new BigDecimal("7"),
                new BigDecimal("2")
        );

        verify(metricService).saveSamples(
                eq(8L),
                any(Instant.class),
                eq(11000L),
                eq(List.of(expected))
        );
    }

    @Test
    void shouldRejectInvalidCounterType()
            throws Exception {

        column(
                IN_ERRORS,
                new OctetString("invalid")
        );

        assertThrows(
                IOException.class,
                () -> collector.collect(target)
        );

        verifyNoInteractions(metricService);
    }

    @Test
    void shouldRejectAgentRestartDuringCollection()
            throws Exception {

        when(client.get(target, UPTIME))
                .thenReturn(
                        uptime(10000),
                        uptime(100)
                );

        assertThrows(
                IOException.class,
                () -> collector.collect(target)
        );

        verifyNoInteractions(metricService);
    }

    private VariableBinding uptime(long value) {

        return new VariableBinding(
                new OID(UPTIME),
                new TimeTicks(value)
        );
    }

    private void column(
            String root,
            Variable value) throws IOException {

        when(client.walk(target, root))
                .thenReturn(
                        List.of(
                                new VariableBinding(
                                        new OID(root + ".2"),
                                        value
                                )
                        )
                );
    }
}
