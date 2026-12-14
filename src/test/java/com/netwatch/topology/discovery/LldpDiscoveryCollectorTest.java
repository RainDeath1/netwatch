
package com.netwatch.topology.discovery;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.topology.model.LldpNeighbor;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.snmp4j.smi.Integer32;
import org.snmp4j.smi.OctetString;
import org.snmp4j.smi.OID;
import org.snmp4j.smi.Variable;
import org.snmp4j.smi.VariableBinding;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LldpDiscoveryCollectorTest {

    private static final String LOCAL =
            "1.0.8802.1.1.2.1.3.7.1";

    private static final String REMOTE =
            "1.0.8802.1.1.2.1.4.1.1";

    private SnmpQueryClient client;

    private ProbeTarget target;

    private LldpDiscoveryCollector collector;

    @BeforeEach
    void setUp() {

        client = mock(SnmpQueryClient.class);

        target = mock(ProbeTarget.class);

        collector = new LldpDiscoveryCollector(client);
    }

    @Test
    void shouldDiscoverNeighbor() throws IOException {

        when(client.walk(target, REMOTE))
                .thenReturn(remoteRows());

        when(client.walk(target, LOCAL))
                .thenReturn(localRows());

        List<LldpNeighbor> neighbors =
                collector.discover(target);

        assertEquals(1, neighbors.size());

        LldpNeighbor neighbor = neighbors.getFirst();

        assertEquals(100L, neighbor.timeMark());

        assertEquals(7, neighbor.localPortNumber());

        assertEquals(1, neighbor.remoteIndex());

        assertEquals(
                "ge-0/0/0",
                neighbor.localPort().displayValue()
        );

        assertEquals(
                "Core Router",
                neighbor.remoteSystemName()
        );

        assertEquals(
                "Gi1/0/1",
                neighbor.remotePort().displayValue()
        );

        assertEquals(
                "Core Uplink",
                neighbor.remotePortDescription()
        );
    }

    @Test
    void shouldPreserveBinaryChassisId() throws IOException {

        when(client.walk(target, REMOTE))
                .thenReturn(remoteRows());

        when(client.walk(target, LOCAL))
                .thenReturn(localRows());

        LldpNeighbor neighbor =
                collector.discover(target).getFirst();

        assertEquals(
                4,
                neighbor.remoteChassis().subtype()
        );

        assertEquals(
                "001122334455",
                neighbor.remoteChassis().hexValue()
        );
    }

    @Test
    void shouldReturnEmptyWithoutNeighbors()
            throws IOException {

        when(client.walk(target, REMOTE))
                .thenReturn(List.of());

        assertTrue(
                collector.discover(target).isEmpty()
        );

        verify(client, never())
                .walk(target, LOCAL);
    }

    @Test
    void shouldHandleMissingLocalPortInformation()
            throws IOException {

        when(client.walk(target, REMOTE))
                .thenReturn(remoteRows());

        when(client.walk(target, LOCAL))
                .thenReturn(List.of());

        LldpNeighbor neighbor =
                collector.discover(target).getFirst();

        assertNull(neighbor.localPort());

        assertEquals(
                7,
                neighbor.localPortNumber()
        );

        assertEquals(
                "Core Router",
                neighbor.remoteSystemName()
        );
    }

    @Test
    void shouldKeepDifferentNeighborsSeparate()
            throws IOException {

        when(client.walk(target, REMOTE))
                .thenReturn(List.of(

                        binding(
                                REMOTE,
                                "5.100.7.1",
                                new OctetString("chassis-1")
                        ),

                        binding(
                                REMOTE,
                                "5.100.7.2",
                                new OctetString("chassis-2")
                        ),

                        binding(
                                REMOTE,
                                "7.100.7.1",
                                new OctetString("eth0")
                        ),

                        binding(
                                REMOTE,
                                "7.100.7.2",
                                new OctetString("eth1")
                        ),

                        binding(
                                REMOTE,
                                "9.100.7.1",
                                new OctetString("Switch-01")
                        ),

                        binding(
                                REMOTE,
                                "9.100.7.2",
                                new OctetString("Switch-02")
                        )
                ));

        when(client.walk(target, LOCAL))
                .thenReturn(localRows());

        List<LldpNeighbor> neighbors =
                collector.discover(target);

        assertEquals(2, neighbors.size());

        assertEquals(
                "Switch-01",
                neighbors.get(0).remoteSystemName()
        );

        assertEquals(
                "Switch-02",
                neighbors.get(1).remoteSystemName()
        );

        assertNotEquals(
                neighbors.get(0).remoteIndex(),
                neighbors.get(1).remoteIndex()
        );
    }

    @Test
    void shouldSkipIncompleteNeighbor()
            throws IOException {

        when(client.walk(target, REMOTE))
                .thenReturn(List.of(

                        binding(
                                REMOTE,
                                "9.100.7.1",
                                new OctetString("Switch-01")
                        )
                ));

        when(client.walk(target, LOCAL))
                .thenReturn(localRows());

        assertTrue(
                collector.discover(target).isEmpty()
        );
    }

    @Test
    void shouldRejectInvalidRemoteOid()
            throws IOException {

        when(client.walk(target, REMOTE))
                .thenReturn(List.of(

                        binding(
                                REMOTE,
                                "9.100.7",
                                new OctetString("Switch-01")
                        )
                ));

        assertThrows(
                IOException.class,
                () -> collector.discover(target)
        );
    }

    @Test
    void shouldPropagateSnmpCommunicationFailure()
            throws IOException {

        when(client.walk(target, REMOTE))
                .thenThrow(
                        new IOException("SNMP request timed out")
                );

        IOException exception = assertThrows(
                IOException.class,
                () -> collector.discover(target)
        );

        assertEquals(
                "SNMP request timed out",
                exception.getMessage()
        );
    }

    private List<VariableBinding> remoteRows() {

        return List.of(

                binding(
                        REMOTE,
                        "4.100.7.1",
                        new Integer32(4)
                ),

                binding(
                        REMOTE,
                        "5.100.7.1",
                        new OctetString(
                                new byte[]{
                                        0x00, 0x11, 0x22,
                                        0x33, 0x44, 0x55
                                }
                        )
                ),

                binding(
                        REMOTE,
                        "6.100.7.1",
                        new Integer32(5)
                ),

                binding(
                        REMOTE,
                        "7.100.7.1",
                        new OctetString("Gi1/0/1")
                ),

                binding(
                        REMOTE,
                        "8.100.7.1",
                        new OctetString("Core Uplink")
                ),

                binding(
                        REMOTE,
                        "9.100.7.1",
                        new OctetString("Core Router")
                )
        );
    }

    private List<VariableBinding> localRows() {

        return List.of(

                binding(
                        LOCAL,
                        "2.7",
                        new Integer32(5)
                ),

                binding(
                        LOCAL,
                        "3.7",
                        new OctetString("ge-0/0/0")
                ),

                binding(
                        LOCAL,
                        "4.7",
                        new OctetString("Uplink")
                )
        );
    }

    private VariableBinding binding(
            String root,
            String suffix,
            Variable value) {

        return new VariableBinding(
                new OID(root + "." + suffix),
                value
        );
    }
}
