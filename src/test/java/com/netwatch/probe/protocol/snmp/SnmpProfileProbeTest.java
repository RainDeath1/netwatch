
package com.netwatch.probe.protocol.snmp;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;
import com.netwatch.snmp.security.SnmpCredentialsResolver;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentMatchers;
import org.mockito.MockedConstruction;

import org.springframework.mock.env.MockEnvironment;

import org.snmp4j.CommunityTarget;
import org.snmp4j.PDU;
import org.snmp4j.Snmp;
import org.snmp4j.Target;
import org.snmp4j.event.ResponseEvent;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnmpProfileProbeTest {

    private SnmpProfileRepository repository;
    private ProbeTargetPolicy targetPolicy;
    private MockEnvironment environment;
    private SnmpProbe probe;

    @BeforeEach
    void setUp() {

        repository = mock(SnmpProfileRepository.class);

        targetPolicy = mock(ProbeTargetPolicy.class);

        environment = new MockEnvironment();

        when(targetPolicy.isAllowed("127.0.0.1"))
                .thenReturn(true);

        SnmpCredentialsResolver resolver =
                new SnmpCredentialsResolver(environment);

        probe = new SnmpProbe(
                targetPolicy,
                repository,
                resolver
        );
    }

    @Test
    void shouldRejectMissingDeviceId() {

        ProbeTarget target = new ProbeTarget(
                "127.0.0.1",
                161,
                null,
                1000
        );

        assertNoNetwork(target);

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectMissingProfile() {

        when(repository.findByDeviceId(1L))
                .thenReturn(Optional.empty());

        assertNoNetwork(target(1L));

        verify(repository).findByDeviceId(1L);
    }

    @Test
    void shouldRejectDisabledProfile() {

        configureV3();

        registerProfile(
                1L,
                SnmpVersion.V3,
                "LINUX",
                false
        );

        assertNoNetwork(target(1L));
    }

    @Test
    void shouldRejectMissingCredentials() {

        registerProfile(
                1L,
                SnmpVersion.V3,
                "LINUX",
                true
        );

        assertNoNetwork(target(1L));
    }

    @Test
    void shouldRejectForbiddenTarget() {

        ProbeTarget target = new ProbeTarget(
                "192.0.2.10",
                161,
                null,
                1000,
                1L
        );

        assertNoNetwork(target);

        verifyNoInteractions(repository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldUseDifferentProfilesForSameHost()
            throws Exception {

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_CISCO_COMMUNITY",
                "lab-community"
        );

        configureV3();

        registerProfile(
                1L,
                SnmpVersion.V2C,
                "CISCO",
                true
        );

        registerProfile(
                2L,
                SnmpVersion.V3,
                "LINUX",
                true
        );

        PDU response = new PDU();

        response.setType(PDU.RESPONSE);

        response.add(
                new VariableBinding(
                        new OID("1.3.6.1.2.1.1.3.0"),
                        new TimeTicks(12345)
                )
        );

        ResponseEvent<UdpAddress> event =
                mock(ResponseEvent.class);

        when(event.getResponse())
                .thenReturn(response);

        try (
                MockedConstruction<DefaultUdpTransportMapping>
                        transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                MockedConstruction<Snmp> snmpClients =
                        mockConstruction(
                                Snmp.class,
                                (client, context) -> {

                                    when(client.get(
                                            any(PDU.class),
                                            ArgumentMatchers
                                                    .<Target<UdpAddress>>any()
                                    )).thenAnswer(invocation -> {

                                        Target<UdpAddress> actualTarget =
                                                invocation.getArgument(1);

                                        assertInstanceOf(
                                                CommunityTarget.class,
                                                actualTarget
                                        );

                                        CommunityTarget<?> communityTarget =
                                                (CommunityTarget<?>) actualTarget;

                                        assertEquals(
                                                new OctetString("lab-community"),
                                                communityTarget.getCommunity()
                                        );

                                        return event;
                                    });
                                }
                        );

                MockedConstruction<SnmpV3Client> v3Clients =
                        mockConstruction(
                                SnmpV3Client.class,
                                (client, context) -> {

                                    assertEquals(
                                            List.of(
                                                    "lab-user",
                                                    "lab-auth-password",
                                                    "lab-priv-password"
                                            ),
                                            context.arguments()
                                    );

                                    when(client.execute(
                                            any(ProbeTarget.class)
                                    )).thenReturn(
                                            ProbeResult.up(15)
                                    );
                                }
                        )
        ) {

            ProbeTarget v2cTarget = target(1L);
            ProbeTarget v3Target = target(2L);

            ProbeResult v2cResult =
                    probe.execute(v2cTarget);

            ProbeResult v3Result =
                    probe.execute(v3Target);

            assertEquals(
                    CheckStatus.UP,
                    v2cResult.status()
            );

            assertEquals(
                    CheckStatus.UP,
                    v3Result.status()
            );

            assertEquals(
                    1,
                    snmpClients.constructed().size()
            );

            assertEquals(
                    1,
                    v3Clients.constructed().size()
            );

            verify(v3Clients.constructed().getFirst())
                    .execute(v3Target);

            verify(repository).findByDeviceId(1L);
            verify(repository).findByDeviceId(2L);
        }
    }

    @Test
    void shouldNotFallbackToV2cAfterV3Failure() {

        configureV3();

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_COMMUNITY",
                "lab-community"
        );

        registerProfile(
                1L,
                SnmpVersion.V3,
                "LINUX",
                true
        );

        try (
                MockedConstruction<DefaultUdpTransportMapping>
                        transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                MockedConstruction<Snmp> snmpClients =
                        mockConstruction(Snmp.class);

                MockedConstruction<SnmpV3Client> v3Clients =
                        mockConstruction(
                                SnmpV3Client.class,
                                (client, context) -> {

                                    when(client.execute(
                                            any(ProbeTarget.class)
                                    )).thenReturn(
                                            ProbeResult.down(
                                                    "SNMPv3 request timed out"
                                            )
                                    );
                                }
                        )
        ) {

            ProbeResult result = probe.execute(
                    target(1L)
            );

            assertEquals(
                    CheckStatus.DOWN,
                    result.status()
            );

            assertEquals(
                    1,
                    v3Clients.constructed().size()
            );

            assertTrue(
                    snmpClients.constructed().isEmpty()
            );
        }
    }

    private void assertNoNetwork(ProbeTarget target) {

        try (
                MockedConstruction<DefaultUdpTransportMapping>
                        transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                MockedConstruction<Snmp> snmpClients =
                        mockConstruction(Snmp.class);

                MockedConstruction<SnmpV3Client> v3Clients =
                        mockConstruction(SnmpV3Client.class)
        ) {

            ProbeResult result = probe.execute(target);

            assertEquals(
                    CheckStatus.UNKNOWN,
                    result.status()
            );

            assertTrue(
                    transports.constructed().isEmpty()
            );

            assertTrue(
                    snmpClients.constructed().isEmpty()
            );

            assertTrue(
                    v3Clients.constructed().isEmpty()
            );
        }
    }

    private void configureV3() {

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_USERNAME",
                "lab-user"
        );

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_AUTH_PASSWORD",
                "lab-auth-password"
        );

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_PRIV_PASSWORD",
                "lab-priv-password"
        );
    }

    private void registerProfile(
            Long deviceId,
            SnmpVersion version,
            String credentialKey,
            boolean enabled) {

        SnmpProfile profile = new SnmpProfile(
                deviceId,
                deviceId,
                version,
                credentialKey,
                enabled,
                Instant.EPOCH,
                Instant.EPOCH
        );

        when(repository.findByDeviceId(deviceId))
                .thenReturn(Optional.of(profile));
    }

    private ProbeTarget target(Long deviceId) {

        return new ProbeTarget(
                "127.0.0.1",
                161,
                null,
                1000,
                deviceId
        );
    }
}
