
package com.netwatch.topology.discovery;

import com.netwatch.device.DeviceType;
import com.netwatch.topology.model.LldpNeighbor;
import com.netwatch.topology.model.LldpNeighbor.Identifier;
import com.netwatch.topology.model.TopologyNode;
import com.netwatch.topology.repository.TopologyRepository;
import com.netwatch.topology.repository.TopologyRepository.InterfaceIdentity;
import com.netwatch.topology.discovery.LldpNeighborResolver.Resolution;
import com.netwatch.topology.discovery.LldpNeighborResolver.ResolutionStatus;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LldpNeighborResolverTest {

    private TopologyRepository repository;

    private LldpNeighborResolver resolver;

    @BeforeEach
    void setUp() {

        repository = mock(TopologyRepository.class);

        resolver = new LldpNeighborResolver(repository);

        when(repository.findNodes())
                .thenReturn(List.of(
                        device(7L, "Core Router", true),
                        device(8L, "Access Switch", true)
                ));

        when(repository.findInterfaceIdentities())
                .thenReturn(List.of(
                        new InterfaceIdentity(
                                4L,
                                7L,
                                "ge-0/0/0",
                                "00:11:22:33:44:55"
                        ),
                        new InterfaceIdentity(
                                2L,
                                8L,
                                "Gi1/0/1",
                                "00:AA:BB:CC:DD:EE"
                        )
                ));
    }

    @Test
    void shouldResolveNeighborByInterfaceNames() {

        Resolution result = resolve(
                neighbor(
                        "ACCESS SWITCH",
                        portName("ge-0/0/0"),
                        portName("Gi1/0/1")
                )
        );

        assertEquals(
                ResolutionStatus.RESOLVED,
                result.status()
        );

        assertEquals(7L, result.sourceDeviceId());
        assertEquals(4L, result.sourceInterfaceId());
        assertEquals(8L, result.targetDeviceId());
        assertEquals(2L, result.targetInterfaceId());
    }

    @Test
    void shouldResolveNeighborByMacAddresses() {

        Resolution result = resolve(
                neighbor(
                        "Access Switch",

                        new Identifier(
                                3,
                                "001122334455",
                                "00:11:22:33:44:55"
                        ),

                        new Identifier(
                                3,
                                "00aabbccddee",
                                "00:aa:bb:cc:dd:ee"
                        )
                )
        );

        assertEquals(
                ResolutionStatus.RESOLVED,
                result.status()
        );

        assertEquals(4L, result.sourceInterfaceId());
        assertEquals(2L, result.targetInterfaceId());
    }

    @Test
    void shouldRejectUnknownRemoteDevice() {

        Resolution result = resolve(
                neighbor(
                        "Unknown Router",
                        portName("ge-0/0/0"),
                        portName("Gi1/0/1")
                )
        );

        assertEquals(
                ResolutionStatus.REMOTE_DEVICE_NOT_FOUND,
                result.status()
        );

        assertNull(result.targetDeviceId());
    }

    @Test
    void shouldRejectAmbiguousDeviceName() {

        when(repository.findNodes())
                .thenReturn(List.of(
                        device(7L, "Core Router", true),
                        device(8L, "Access Switch", true),
                        device(9L, "Access Switch", true)
                ));

        assertEquals(
                ResolutionStatus.AMBIGUOUS_DEVICE,
                resolve(defaultNeighbor()).status()
        );
    }

    @Test
    void shouldRejectDisabledRemoteDevice() {

        when(repository.findNodes())
                .thenReturn(List.of(
                        device(7L, "Core Router", true),
                        device(8L, "Access Switch", false)
                ));

        assertEquals(
                ResolutionStatus.DEVICE_DISABLED,
                resolve(defaultNeighbor()).status()
        );
    }

    @Test
    void shouldRejectMissingLocalInterface() {

        Resolution result = resolve(
                neighbor(
                        "Access Switch",
                        null,
                        portName("Gi1/0/1")
                )
        );

        assertEquals(
                ResolutionStatus.LOCAL_INTERFACE_NOT_FOUND,
                result.status()
        );
    }

    @Test
    void shouldRejectUnsupportedPortSubtype() {

        Resolution result = resolve(
                neighbor(
                        "Access Switch",
                        portName("ge-0/0/0"),
                        new Identifier(
                                7,
                                "31",
                                "1"
                        )
                )
        );

        assertEquals(
                ResolutionStatus.REMOTE_INTERFACE_NOT_FOUND,
                result.status()
        );
    }

    @Test
    void shouldRejectAmbiguousInterface() {

        when(repository.findInterfaceIdentities())
                .thenReturn(List.of(
                        new InterfaceIdentity(
                                4L, 7L,
                                "ge-0/0/0", null
                        ),

                        new InterfaceIdentity(
                                2L, 8L,
                                "Gi1/0/1", null
                        ),

                        new InterfaceIdentity(
                                3L, 8L,
                                "Gi1/0/1", null
                        )
                ));

        assertEquals(
                ResolutionStatus.AMBIGUOUS_INTERFACE,
                resolve(defaultNeighbor()).status()
        );
    }

    @Test
    void shouldRejectSelfLink() {

        Resolution result = resolve(
                neighbor(
                        "Core Router",
                        portName("ge-0/0/0"),
                        portName("ge-0/0/0")
                )
        );

        assertEquals(
                ResolutionStatus.SELF_LINK,
                result.status()
        );
    }

    @Test
    void shouldRejectMissingChassisId() {

        LldpNeighbor neighbor = new LldpNeighbor(
                100L,
                7,
                1,
                portName("ge-0/0/0"),
                null,
                null,
                portName("Gi1/0/1"),
                null,
                "Access Switch"
        );

        assertEquals(
                ResolutionStatus.INVALID_CHASSIS_ID,
                resolve(neighbor).status()
        );
    }

    @Test
    void shouldRejectMissingSourceDevice() {

        when(repository.findNodes())
                .thenReturn(List.of(
                        device(8L, "Access Switch", true)
                ));

        assertEquals(
                ResolutionStatus.SOURCE_DEVICE_NOT_FOUND,
                resolve(defaultNeighbor()).status()
        );
    }

    @Test
    void shouldRejectDisabledSourceDevice() {

        when(repository.findNodes())
                .thenReturn(List.of(
                        device(7L, "Core Router", false),
                        device(8L, "Access Switch", true)
                ));

        assertEquals(
                ResolutionStatus.DEVICE_DISABLED,
                resolve(defaultNeighbor()).status()
        );
    }

    private Resolution resolve(LldpNeighbor neighbor) {

        return resolver.resolve(
                7L,
                List.of(neighbor)
        ).getFirst();
    }

    private LldpNeighbor defaultNeighbor() {

        return neighbor(
                "Access Switch",
                portName("ge-0/0/0"),
                portName("Gi1/0/1")
        );
    }

    private LldpNeighbor neighbor(
            String remoteName,
            Identifier localPort,
            Identifier remotePort) {

        return new LldpNeighbor(
                100L,
                7,
                1,
                localPort,
                "Local uplink",

                new Identifier(
                        4,
                        "001122334455",
                        "00:11:22:33:44:55"
                ),

                remotePort,
                "Remote uplink",
                remoteName
        );
    }

    private Identifier portName(String name) {

        return new Identifier(
                5,
                HexFormat.of().formatHex(
                        name.getBytes(StandardCharsets.UTF_8)
                ),
                name
        );
    }

    private TopologyNode device(
            Long id,
            String name,
            boolean enabled) {

        return new TopologyNode(
                id,
                name,
                "127.0.0.1",
                DeviceType.SWITCH,
                enabled
        );
    }
}
