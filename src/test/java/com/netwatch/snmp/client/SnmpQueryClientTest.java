
package com.netwatch.snmp.client;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;

import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;
import com.netwatch.snmp.security.SnmpCredentialsResolver;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentMatchers;
import org.mockito.MockedConstruction;

import org.snmp4j.*;
import org.snmp4j.event.ResponseEvent;
import org.snmp4j.mp.SnmpConstants;
import org.snmp4j.security.SecurityLevel;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;

import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnmpQueryClientTest {

    private static final String SYS_NAME =
            "1.3.6.1.2.1.1.5.0";

    private SnmpProfileRepository repository;
    private ProbeTargetPolicy targetPolicy;
    private MockEnvironment environment;
    private SnmpQueryClient client;

    @BeforeEach
    void setUp() {

        repository = mock(SnmpProfileRepository.class);

        targetPolicy = mock(ProbeTargetPolicy.class);

        environment = new MockEnvironment();

        when(targetPolicy.isAllowed("127.0.0.1"))
                .thenReturn(true);

        client = new SnmpQueryClient(
                targetPolicy,
                repository,
                new SnmpCredentialsResolver(environment)
        );
    }

    @Test
    void shouldGetOidUsingV2c() throws Exception {

        configureV2c();

        ResponseEvent<UdpAddress> event =
                response(SYS_NAME, "NetWatch V2C");

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockConstruction(
                        Snmp.class,
                        (session, context) -> {

                            when(session.get(
                                    any(PDU.class),
                                    ArgumentMatchers
                                            .<Target<UdpAddress>>any()
                            )).thenAnswer(invocation -> {

                                PDU request =
                                        invocation.getArgument(0);

                                Target<UdpAddress> target =
                                        invocation.getArgument(1);

                                assertEquals(
                                        PDU.GET,
                                        request.getType()
                                );

                                assertEquals(
                                        new OID(SYS_NAME),
                                        request.get(0).getOid()
                                );

                                assertInstanceOf(
                                        CommunityTarget.class,
                                        target
                                );

                                assertEquals(
                                        SnmpConstants.version2c,
                                        target.getVersion()
                                );

                                CommunityTarget<?> communityTarget =
                                        (CommunityTarget<?>) target;

                                assertEquals(
                                        new OctetString("lab-community"),
                                        communityTarget.getCommunity()
                                );

                                return event;
                            });
                        }
                )
        ) {

            VariableBinding result =
                    client.get(target(), SYS_NAME);

            assertEquals(
                    new OID(SYS_NAME),
                    result.getOid()
            );

            assertEquals(
                    "NetWatch V2C",
                    result.getVariable().toString()
            );

            assertEquals(
                    1,
                    sessions.constructed().size()
            );

            verify(sessions.constructed().getFirst())
                    .close();
        }
    }

    @Test
    void shouldGetOidUsingV3() throws Exception {

        configureV3();

        ResponseEvent<UdpAddress> event =
                response(SYS_NAME, "NetWatch V3");

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockConstruction(
                        Snmp.class,
                        (session, context) -> {

                            when(session.get(
                                    any(PDU.class),
                                    ArgumentMatchers
                                            .<Target<UdpAddress>>any()
                            )).thenAnswer(invocation -> {

                                PDU request =
                                        invocation.getArgument(0);

                                Target<UdpAddress> target =
                                        invocation.getArgument(1);

                                assertInstanceOf(
                                        ScopedPDU.class,
                                        request
                                );

                                assertInstanceOf(
                                        UserTarget.class,
                                        target
                                );

                                assertEquals(
                                        SnmpConstants.version3,
                                        target.getVersion()
                                );

                                assertEquals(
                                        SecurityLevel.AUTH_PRIV,
                                        target.getSecurityLevel()
                                );

                                assertEquals(
                                        new OID(SYS_NAME),
                                        request.get(0).getOid()
                                );

                                return event;
                            });
                        }
                )
        ) {

            VariableBinding result =
                    client.get(target(), SYS_NAME);

            assertEquals(
                    "NetWatch V3",
                    result.getVariable().toString()
            );

            assertEquals(
                    1,
                    sessions.constructed().size()
            );

            verify(sessions.constructed().getFirst())
                    .close();
        }
    }

    @Test
    void shouldRejectInvalidOid() {

        assertThrows(
                IllegalArgumentException.class,
                () -> client.get(target(), "invalid-oid")
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectForbiddenTarget() {

        ProbeTarget forbidden = new ProbeTarget(
                "192.0.2.10",
                161,
                null,
                1000,
                7L
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> client.get(forbidden, SYS_NAME)
        );

        verifyNoInteractions(repository);
    }

    @Test
    void shouldRejectMissingProfile() {

        when(repository.findByDeviceId(7L))
                .thenReturn(Optional.empty());

        assertNoSession(
                IllegalStateException.class
        );
    }

    @Test
    void shouldRejectDisabledProfile() {

        registerProfile(
                SnmpVersion.V2C,
                "CISCO",
                false
        );

        assertNoSession(
                IllegalStateException.class
        );
    }

    @Test
    void shouldRejectMissingCredentials() {

        registerProfile(
                SnmpVersion.V3,
                "LINUX",
                true
        );

        assertNoSession(
                IllegalStateException.class
        );
    }

    @Test
    void shouldHandleTimeout() throws Exception {

        configureV2c();

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockConstruction(
                        Snmp.class
                )
        ) {

            IOException exception = assertThrows(
                    IOException.class,
                    () -> client.get(target(), SYS_NAME)
            );

            assertEquals(
                    "SNMP request timed out",
                    exception.getMessage()
            );

            assertEquals(
                    1,
                    sessions.constructed().size()
            );

            verify(sessions.constructed().getFirst())
                    .close();
        }
    }

    @Test
    void shouldRejectUnexpectedOid() throws Exception {

        configureV2c();

        ResponseEvent<UdpAddress> event =
                response(
                        "1.3.6.1.2.1.1.1.0",
                        "Unexpected response"
                );

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockConstruction(
                        Snmp.class,
                        (session, context) -> {

                            when(session.get(
                                    any(PDU.class),
                                    ArgumentMatchers
                                            .<Target<UdpAddress>>any()
                            )).thenReturn(event);
                        }
                )
        ) {

            assertThrows(
                    IOException.class,
                    () -> client.get(target(), SYS_NAME)
            );
        }
    }

    private void assertNoSession(
            Class<? extends Throwable> exceptionType) {

        try (
                MockedConstruction<DefaultUdpTransportMapping>
                        transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                MockedConstruction<Snmp> sessions =
                        mockConstruction(Snmp.class)
        ) {

            assertThrows(
                    exceptionType,
                    () -> client.get(target(), SYS_NAME)
            );

            assertTrue(
                    transports.constructed().isEmpty()
            );

            assertTrue(
                    sessions.constructed().isEmpty()
            );
        }
    }

    private void configureV2c() {

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_CISCO_COMMUNITY",
                "lab-community"
        );

        registerProfile(
                SnmpVersion.V2C,
                "CISCO",
                true
        );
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

        registerProfile(
                SnmpVersion.V3,
                "LINUX",
                true
        );
    }

    private void registerProfile(
            SnmpVersion version,
            String key,
            boolean enabled) {

        SnmpProfile profile = new SnmpProfile(
                1L,
                7L,
                version,
                key,
                enabled,
                Instant.EPOCH,
                Instant.EPOCH
        );

        when(repository.findByDeviceId(7L))
                .thenReturn(Optional.of(profile));
    }

    @SuppressWarnings("unchecked")
    private ResponseEvent<UdpAddress> response(
            String oid,
            String value) {

        PDU response = new PDU();

        response.setType(PDU.RESPONSE);

        response.add(
                new VariableBinding(
                        new OID(oid),
                        new OctetString(value)
                )
        );

        ResponseEvent<UdpAddress> event =
                mock(ResponseEvent.class);

        when(event.getResponse())
                .thenReturn(response);

        return event;
    }

    private ProbeTarget target() {

        return new ProbeTarget(
                "127.0.0.1",
                161,
                null,
                1000,
                7L
        );
    }
}
