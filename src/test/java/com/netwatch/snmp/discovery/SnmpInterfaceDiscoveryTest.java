
package com.netwatch.snmp.discovery;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.snmp.discovery.SnmpInterfaceDiscovery;
import com.netwatch.snmp.model.DiscoveredInterface;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.snmp4j.smi.*;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnmpInterfaceDiscoveryTest {

    private static final String IF_INDEX =
            "1.3.6.1.2.1.2.2.1.1";

    private static final String IF_DESCR =
            "1.3.6.1.2.1.2.2.1.2";

    private static final String IF_SPEED =
            "1.3.6.1.2.1.2.2.1.5";

    private static final String IF_MAC =
            "1.3.6.1.2.1.2.2.1.6";

    private static final String IF_ADMIN =
            "1.3.6.1.2.1.2.2.1.7";

    private static final String IF_OPER =
            "1.3.6.1.2.1.2.2.1.8";

    private static final String IF_NAME =
            "1.3.6.1.2.1.31.1.1.1.1";

    private static final String IF_HIGH_SPEED =
            "1.3.6.1.2.1.31.1.1.1.15";

    private static final String IF_ALIAS =
            "1.3.6.1.2.1.31.1.1.1.18";

    private SnmpQueryClient client;
    private SnmpInterfaceDiscovery discovery;

    private final ProbeTarget target =
            new ProbeTarget(
                    "127.0.0.1",
                    1162,
                    null,
                    5000,
                    8L
            );

    @BeforeEach
    void setUp() throws Exception {

        client = mock(SnmpQueryClient.class);

        discovery = new SnmpInterfaceDiscovery(client);

        when(client.walk(eq(target), anyString()))
                .thenReturn(List.of());
    }

    @Test
    void shouldDiscoverInterfaceWithAllProperties()
            throws Exception {

        column(IF_INDEX, 2, new Integer32(2));

        column(IF_NAME, 2,
                new OctetString("eth0"));

        column(IF_DESCR, 2,
                new OctetString("Ethernet adapter"));

        column(IF_ALIAS, 2,
                new OctetString("Uplink"));

        column(IF_SPEED, 2,
                new Gauge32(4294967295L));

        column(IF_HIGH_SPEED, 2,
                new Gauge32(10000));

        column(IF_ADMIN, 2,
                new Integer32(1));

        column(IF_OPER, 2,
                new Integer32(2));

        column(IF_MAC, 2,
                new OctetString(new byte[]{
                        0x00, 0x11, 0x22,
                        0x33, 0x44, 0x55
                }));

        List<DiscoveredInterface> result =
                discovery.discover(target);

        assertEquals(1, result.size());

        DiscoveredInterface item = result.getFirst();

        assertEquals(2, item.interfaceIndex());
        assertEquals("eth0", item.name());
        assertEquals("Uplink", item.description());

        assertEquals(
                "00:11:22:33:44:55",
                item.macAddress()
        );

        assertEquals(
                10_000_000_000L,
                item.speedBps().longValue()
        );

        assertEquals("UP", item.adminStatus());
        assertEquals("DOWN", item.operStatus());
    }

    @Test
    void shouldUseDescriptionWhenNameIsMissing()
            throws Exception {

        column(IF_INDEX, 1, new Integer32(1));

        column(IF_DESCR, 1,
                new OctetString("Loopback"));

        DiscoveredInterface item =
                discovery.discover(target).getFirst();

        assertEquals("Loopback", item.name());

        assertEquals("UNKNOWN", item.adminStatus());
        assertEquals("UNKNOWN", item.operStatus());

        assertNull(item.macAddress());
        assertNull(item.speedBps());
    }

    @Test
    void shouldRejectEmptyInterfaceList() {

        assertThrows(
                IOException.class,
                () -> discovery.discover(target)
        );
    }

    @Test
    void shouldRejectInvalidInterfaceIndex()
            throws Exception {

        column(IF_INDEX, 2, new Integer32(5));

        assertThrows(
                IOException.class,
                () -> discovery.discover(target)
        );
    }

    private void column(
            String root,
            int index,
            Variable value) throws IOException {

        when(client.walk(target, root))
                .thenReturn(
                        List.of(
                                new VariableBinding(
                                        new OID(root + "." + index),
                                        value
                                )
                        )
                );
    }
}
