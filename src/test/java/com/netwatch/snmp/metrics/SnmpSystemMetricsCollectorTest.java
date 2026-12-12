
package com.netwatch.snmp.metrics;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.snmp.service.SystemMetricService;
import com.netwatch.snmp.service.SystemMetricService.SystemSample;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.snmp4j.smi.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static com.netwatch.snmp.service.SystemMetricService.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnmpSystemMetricsCollectorTest {

    private static final String CPU =
            "1.3.6.1.2.1.25.3.3.1.2";

    private static final String STORAGE_TYPE =
            "1.3.6.1.2.1.25.2.3.1.2";

    private static final String RAM_TYPE =
            "1.3.6.1.2.1.25.2.1.2";

    private static final String UNITS =
            "1.3.6.1.2.1.25.2.3.1.4.7";

    private static final String SIZE =
            "1.3.6.1.2.1.25.2.3.1.5.7";

    private static final String USED =
            "1.3.6.1.2.1.25.2.3.1.6.7";

    private static final String OS_UPTIME =
            "1.3.6.1.2.1.25.1.1.0";

    private static final String SNMP_UPTIME =
            "1.3.6.1.2.1.1.3.0";

    private final ProbeTarget target =
            new ProbeTarget(
                    "127.0.0.1",
                    1162,
                    null,
                    5000,
                    8L
            );

    private SnmpQueryClient client;

    private SystemMetricService metricService;

    private SnmpSystemMetricsCollector collector;

    @BeforeEach
    void setUp() throws Exception {

        client = mock(SnmpQueryClient.class);

        metricService =
                mock(SystemMetricService.class);

        collector = new SnmpSystemMetricsCollector(
                client,
                metricService
        );

        when(client.walk(target, CPU))
                .thenReturn(List.of(
                        binding(CPU + ".1", new Integer32(20)),
                        binding(CPU + ".2", new Integer32(60))
                ));

        when(client.walk(target, STORAGE_TYPE))
                .thenReturn(List.of(
                        binding(
                                STORAGE_TYPE + ".3",
                                new OID("1.3.6.1.2.1.25.2.1.3")
                        ),
                        binding(
                                STORAGE_TYPE + ".7",
                                new OID(RAM_TYPE)
                        )
                ));

        when(client.get(target, UNITS))
                .thenReturn(
                        binding(UNITS, new Integer32(1024))
                );

        when(client.get(target, SIZE))
                .thenReturn(
                        binding(SIZE, new Integer32(1000))
                );

        when(client.get(target, USED))
                .thenReturn(
                        binding(USED, new Integer32(250))
                );

        when(client.get(target, OS_UPTIME))
                .thenReturn(
                        binding(OS_UPTIME, new TimeTicks(30000))
                );

        when(client.get(target, SNMP_UPTIME))
                .thenReturn(
                        binding(SNMP_UPTIME, new TimeTicks(10000)),
                        binding(SNMP_UPTIME, new TimeTicks(11000))
                );
    }

    @Test
    void shouldCollectAllSystemMetrics()
            throws Exception {

        when(metricService.saveSamples(
                eq(8L),
                any(Instant.class),
                anyList()
        )).thenReturn(7);

        var result = collector.collect(target);

        List<SystemSample> expected = List.of(
                sample(CPU_UTILIZATION, "40.000000", "%"),
                sample(MEMORY_TOTAL, "1024000", "bytes"),
                sample(MEMORY_USED, "256000", "bytes"),
                sample(MEMORY_FREE, "768000", "bytes"),
                sample(MEMORY_UTILIZATION, "25.000000", "%"),
                sample(SYSTEM_UPTIME, "300.00", "seconds"),
                sample(AGENT_UPTIME, "110.00", "seconds")
        );

        verify(metricService).saveSamples(
                eq(8L),
                any(Instant.class),
                eq(expected)
        );

        assertEquals(8L, result.deviceId());
        assertEquals(7, result.savedMetrics());
    }

    @Test
    void shouldHandleMissingCpuAndMemory()
            throws Exception {

        when(client.walk(target, CPU))
                .thenReturn(List.of());

        when(client.walk(target, STORAGE_TYPE))
                .thenReturn(List.of());

        collector.collect(target);

        verify(metricService).saveSamples(
                eq(8L),
                any(Instant.class),
                eq(List.of(
                        sample(
                                SYSTEM_UPTIME,
                                "300.00",
                                "seconds"
                        ),
                        sample(
                                AGENT_UPTIME,
                                "110.00",
                                "seconds"
                        )
                ))
        );
    }

    @Test
    void shouldRejectInvalidCpuUtilization()
            throws Exception {

        when(client.walk(target, CPU))
                .thenReturn(List.of(
                        binding(
                                CPU + ".1",
                                new Integer32(101)
                        )
                ));

        assertThrows(
                IOException.class,
                () -> collector.collect(target)
        );

        verifyNoInteractions(metricService);
    }

    @Test
    void shouldRejectInvalidMemoryValues()
            throws Exception {

        when(client.get(target, USED))
                .thenReturn(
                        binding(USED, new Integer32(1500))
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

        when(client.get(target, SNMP_UPTIME))
                .thenReturn(
                        binding(
                                SNMP_UPTIME,
                                new TimeTicks(10000)
                        ),
                        binding(
                                SNMP_UPTIME,
                                new TimeTicks(100)
                        )
                );

        assertThrows(
                IOException.class,
                () -> collector.collect(target)
        );

        verifyNoInteractions(metricService);
    }

    private VariableBinding binding(
            String oid,
            Variable variable) {

        return new VariableBinding(
                new OID(oid),
                variable
        );
    }

    private SystemSample sample(
            String name,
            String value,
            String unit) {

        return new SystemSample(
                name,
                new BigDecimal(value),
                unit
        );
    }
}
