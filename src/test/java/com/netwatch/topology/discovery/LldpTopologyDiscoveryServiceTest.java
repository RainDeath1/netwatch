
package com.netwatch.topology.discovery;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.topology.model.LldpNeighbor;
import com.netwatch.topology.model.LldpNeighbor.Identifier;

import com.netwatch.topology.discovery.LldpNeighborResolver.Resolution;
import com.netwatch.topology.discovery.LldpNeighborResolver.ResolutionStatus;
import com.netwatch.topology.discovery.LldpTopologyDiscoveryService.ConfirmedLink;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.snmp4j.smi.Integer32;
import org.snmp4j.smi.OctetString;
import org.snmp4j.smi.OID;
import org.snmp4j.smi.VariableBinding;

import java.io.IOException;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LldpTopologyDiscoveryServiceTest {

    private static final String CHASSIS_SUBTYPE =
            "1.0.8802.1.1.2.1.3.1.0";

    private static final String CHASSIS_ID =
            "1.0.8802.1.1.2.1.3.2.0";

    private static final String SOURCE_MAC =
            "001122334455";

    private static final String TARGET_MAC =
            "00aabbccddee";

    private SnmpQueryClient client;

    private LldpDiscoveryCollector collector;

    private LldpNeighborResolver resolver;

    private LldpTopologyDiscoveryService service;

    private ProbeTarget source;

    private ProbeTarget target;

    private LldpNeighbor sourceNeighbor;

    private LldpNeighbor targetNeighbor;

    private Resolution forward;

    private Resolution reverse;

    @BeforeEach
    void setUp() throws IOException {

        client = mock(SnmpQueryClient.class);

        collector = mock(LldpDiscoveryCollector.class);

        resolver = mock(LldpNeighborResolver.class);

        source = mock(ProbeTarget.class);

        target = mock(ProbeTarget.class);

        when(source.deviceId()).thenReturn(7L);

        when(target.deviceId()).thenReturn(8L);

        service = new LldpTopologyDiscoveryService(
                client,
                collector,
                resolver
        );

        mockChassis(source, SOURCE_MAC);

        mockChassis(target, TARGET_MAC);

        sourceNeighbor = neighbor(
                TARGET_MAC,
                "Access Switch"
        );

        targetNeighbor = neighbor(
                SOURCE_MAC,
                "Core Router"
        );

        forward = new Resolution(
                sourceNeighbor,
                7L,
                4L,
                8L,
                2L,
                ResolutionStatus.RESOLVED
        );

        reverse = new Resolution(
                targetNeighbor,
                8L,
                2L,
                7L,
                4L,
                ResolutionStatus.RESOLVED
        );

        when(collector.discover(source))
                .thenReturn(List.of(sourceNeighbor));

        when(collector.discover(target))
                .thenReturn(List.of(targetNeighbor));

        when(resolver.resolve(
                7L,
                List.of(sourceNeighbor)))
                .thenReturn(List.of(forward));

        when(resolver.resolve(
                8L,
                List.of(targetNeighbor)))
                .thenReturn(List.of(reverse));
    }

    @Test
    void shouldConfirmReciprocalLink()
            throws IOException {

        List<ConfirmedLink> links =
                service.discover(source, target);

        assertEquals(1, links.size());

        ConfirmedLink link = links.getFirst();

        assertEquals(7L, link.sourceDeviceId());

        assertEquals(8L, link.targetDeviceId());

        assertEquals(4L, link.sourceInterfaceId());

        assertEquals(2L, link.targetInterfaceId());
    }

    @Test
    void shouldRejectOneWayDiscovery()
            throws IOException {

        when(resolver.resolve(
                8L,
                List.of(targetNeighbor)))
                .thenReturn(List.of());

        assertTrue(
                service.discover(source, target).isEmpty()
        );
    }

    @Test
    void shouldRejectWrongTargetChassis()
            throws IOException {

        mockChassis(target, "00ffeeddccbb");

        assertTrue(
                service.discover(source, target).isEmpty()
        );
    }

    @Test
    void shouldRejectWrongSourceChassis()
            throws IOException {

        mockChassis(source, "00ffeeddccbb");

        assertTrue(
                service.discover(source, target).isEmpty()
        );
    }

    @Test
    void shouldRejectMismatchedPorts()
            throws IOException {

        Resolution incorrectReverse = new Resolution(
                targetNeighbor,
                8L,
                99L,
                7L,
                4L,
                ResolutionStatus.RESOLVED
        );

        when(resolver.resolve(
                8L,
                List.of(targetNeighbor)))
                .thenReturn(List.of(incorrectReverse));

        assertTrue(
                service.discover(source, target).isEmpty()
        );
    }

    @Test
    void shouldRemoveDuplicateConfirmedLinks()
            throws IOException {

        when(resolver.resolve(
                7L,
                List.of(sourceNeighbor)))
                .thenReturn(List.of(forward, forward));

        when(resolver.resolve(
                8L,
                List.of(targetNeighbor)))
                .thenReturn(List.of(reverse, reverse));

        assertEquals(
                1,
                service.discover(source, target).size()
        );
    }

    @Test
    void shouldRejectIdenticalDevices() {

        assertThrows(
                IllegalArgumentException.class,
                () -> service.discover(source, source)
        );
    }

    @Test
    void shouldRejectIdenticalChassisIds()
            throws IOException {

        mockChassis(target, SOURCE_MAC);

        assertTrue(
                service.discover(source, target).isEmpty()
        );

        verifyNoInteractions(collector, resolver);
    }

    @Test
    void shouldRejectInvalidChassisSubtype()
            throws IOException {

        when(client.get(target, CHASSIS_SUBTYPE))
                .thenReturn(
                        new VariableBinding(
                                new OID(CHASSIS_SUBTYPE),
                                new Integer32(99)
                        )
                );

        assertThrows(
                IOException.class,
                () -> service.discover(source, target)
        );
    }

    @Test
    void shouldPropagateSnmpFailure()
            throws IOException {

        when(collector.discover(source))
                .thenThrow(
                        new IOException("SNMP request timed out")
                );

        IOException exception = assertThrows(
                IOException.class,
                () -> service.discover(source, target)
        );

        assertEquals(
                "SNMP request timed out",
                exception.getMessage()
        );
    }

    private void mockChassis(
            ProbeTarget target,
            String mac) throws IOException {

        when(client.get(target, CHASSIS_SUBTYPE))
                .thenReturn(
                        new VariableBinding(
                                new OID(CHASSIS_SUBTYPE),
                                new Integer32(4)
                        )
                );

        when(client.get(target, CHASSIS_ID))
                .thenReturn(
                        new VariableBinding(
                                new OID(CHASSIS_ID),
                                new OctetString(
                                        HexFormat.of()
                                                .parseHex(mac)
                                )
                        )
                );
    }

    private LldpNeighbor neighbor(
            String chassis,
            String remoteName) {

        return new LldpNeighbor(
                100L,
                7,
                1,
                null,
                null,

                new Identifier(
                        4,
                        chassis,
                        chassis
                ),

                null,
                null,
                remoteName
        );
    }
}
