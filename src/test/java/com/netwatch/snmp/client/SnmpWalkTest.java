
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnmpWalkTest {

    private static final String IF_DESCR =
            "1.3.6.1.2.1.2.2.1.2";

    private static final String OUTSIDE_ROOT =
            "1.3.6.1.2.1.2.2.1.3.1";

    private SnmpProfileRepository repository;
    private ProbeTargetPolicy targetPolicy;
    private MockEnvironment environment;
    private SnmpQueryClient client;

    private final List<PDU> requests =
            new ArrayList<>();

    private final List<Target<UdpAddress>> targets =
            new ArrayList<>();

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

        requests.clear();
        targets.clear();
    }

    @Test
    void shouldWalkMultipleResponsesUsingV2c()
            throws Exception {

        configureV2c();

        PDU first = response(
                binding(IF_DESCR + ".1", "lo"),
                binding(IF_DESCR + ".2", "eth0")
        );

        PDU second = response(
                binding(IF_DESCR + ".3", "eth1"),
                binding(OUTSIDE_ROOT, "outside")
        );

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockSessions(
                        first,
                        second
                )
        ) {

            List<VariableBinding> result =
                    client.walk(target(), IF_DESCR);

            assertEquals(3, result.size());

            assertEquals(
                    "lo",
                    result.get(0).getVariable().toString()
            );

            assertEquals(
                    "eth0",
                    result.get(1).getVariable().toString()
            );

            assertEquals(
                    "eth1",
                    result.get(2).getVariable().toString()
            );

            assertEquals(2, requests.size());

            assertEquals(
                    PDU.GETBULK,
                    requests.get(0).getType()
            );

            assertEquals(
                    new OID(IF_DESCR),
                    requests.get(0).get(0).getOid()
            );

            assertEquals(
                    new OID(IF_DESCR + ".2"),
                    requests.get(1).get(0).getOid()
            );

            assertEquals(
                    20,
                    requests.get(0).getMaxRepetitions()
            );

            assertEquals(
                    0,
                    requests.get(0).getNonRepeaters()
            );

            assertEquals(
                    SnmpConstants.version2c,
                    targets.getFirst().getVersion()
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
    void shouldWalkUsingV3AndStopAtEndOfMib()
            throws Exception {

        configureV3();

        PDU reply = response(
                binding(IF_DESCR + ".1", "lo"),
                binding(IF_DESCR + ".2", "eth0"),

                new VariableBinding(
                        new OID(IF_DESCR + ".2"),
                        Null.endOfMibView
                )
        );

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockSessions(reply)
        ) {

            List<VariableBinding> result =
                    client.walk(target(), IF_DESCR);

            assertEquals(2, result.size());

            assertEquals(1, requests.size());

            assertInstanceOf(
                    ScopedPDU.class,
                    requests.getFirst()
            );

            assertInstanceOf(
                    UserTarget.class,
                    targets.getFirst()
            );

            assertEquals(
                    SnmpConstants.version3,
                    targets.getFirst().getVersion()
            );

            assertEquals(
                    SecurityLevel.AUTH_PRIV,
                    targets.getFirst().getSecurityLevel()
            );

            verify(sessions.constructed().getFirst())
                    .close();
        }
    }

    @Test
    void shouldReturnEmptyListOutsideRoot()
            throws Exception {

        configureV2c();

        PDU reply = response(
                binding(OUTSIDE_ROOT, "outside")
        );

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockSessions(reply)
        ) {

            List<VariableBinding> result =
                    client.walk(target(), IF_DESCR);

            assertTrue(result.isEmpty());

            assertEquals(1, requests.size());
        }
    }

    @Test
    void shouldRejectRepeatedOid() {

        configureV2c();

        PDU first = response(
                binding(IF_DESCR + ".1", "lo")
        );

        PDU second = response(
                binding(IF_DESCR + ".1", "lo")
        );

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockSessions(
                        first,
                        second
                )
        ) {

            IOException exception = assertThrows(
                    IOException.class,
                    () -> client.walk(target(), IF_DESCR)
            );

            assertEquals(
                    "Non-increasing OID in SNMP walk",
                    exception.getMessage()
            );

            assertEquals(2, requests.size());
        }
    }

    @Test
    void shouldRejectEmptyResponse() {

        configureV2c();

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockSessions(response())
        ) {

            IOException exception = assertThrows(
                    IOException.class,
                    () -> client.walk(target(), IF_DESCR)
            );

            assertEquals(
                    "Empty SNMP walk response",
                    exception.getMessage()
            );
        }
    }

    @Test
    void shouldRejectTimeoutWithoutReturningPartialResults()
            throws Exception {

        configureV2c();

        PDU first = response(
                binding(IF_DESCR + ".1", "lo")
        );

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockSessions(first, null)
        ) {

            IOException exception = assertThrows(
                    IOException.class,
                    () -> client.walk(target(), IF_DESCR)
            );

            assertEquals(
                    "SNMP request timed out",
                    exception.getMessage()
            );

            assertEquals(2, requests.size());

            verify(sessions.constructed().getFirst())
                    .close();
        }
    }

    @Test
    void shouldRejectDisabledProfile() {

        registerProfile(
                SnmpVersion.V2C,
                "CISCO",
                false
        );

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockConstruction(Snmp.class)
        ) {

            assertThrows(
                    IllegalStateException.class,
                    () -> client.walk(target(), IF_DESCR)
            );

            assertTrue(
                    sessions.constructed().isEmpty()
            );

            assertTrue(
                    transports.constructed().isEmpty()
            );
        }
    }

    @Test
    void shouldStopAfterRequestLimit() {

        configureV2c();

        PDU[] replies = new PDU[128];

        for (int i = 0; i < replies.length; i++) {

            replies[i] = response(
                    binding(
                            IF_DESCR + "." + (i + 1),
                            "eth" + i
                    )
            );
        }

        try (
                var transports = mockConstruction(
                        DefaultUdpTransportMapping.class
                );

                var sessions = mockSessions(replies)
        ) {

            IOException exception = assertThrows(
                    IOException.class,
                    () -> client.walk(target(), IF_DESCR)
            );

            assertEquals(
                    "SNMP walk request limit exceeded",
                    exception.getMessage()
            );

            assertEquals(128, requests.size());
        }
    }

    private MockedConstruction<Snmp> mockSessions(
            PDU... replies) {

        List<ResponseEvent<UdpAddress>> events =
                new ArrayList<>();

        for (PDU reply : replies) {

            events.add(
                    reply == null
                            ? null
                            : responseEvent(reply)
            );
        }

        return mockConstruction(
                Snmp.class,
                (session, context) -> {

                    when(session.getBulk(
                            any(PDU.class),
                            ArgumentMatchers
                                    .<Target<UdpAddress>>any()
                    )).thenAnswer(invocation -> {

                        PDU request =
                                invocation.getArgument(0);

                        Target<UdpAddress> target =
                                invocation.getArgument(1);

                        int index = requests.size();

                        requests.add(request);
                        targets.add(target);

                        if (index >= events.size()) {

                            throw new AssertionError(
                                    "Unexpected GETBULK request"
                            );
                        }

                        return events.get(index);
                    });
                }
        );
    }

    @SuppressWarnings("unchecked")
    private ResponseEvent<UdpAddress> responseEvent(
            PDU response) {

        ResponseEvent<UdpAddress> event =
                mock(ResponseEvent.class);

        when(event.getResponse())
                .thenReturn(response);

        return event;
    }

    private PDU response(VariableBinding... bindings) {

        PDU response = new PDU();

        response.setType(PDU.RESPONSE);

        for (VariableBinding binding : bindings) {

            response.add(binding);
        }

        return response;
    }

    private VariableBinding binding(
            String oid,
            String value) {

        return new VariableBinding(
                new OID(oid),
                new OctetString(value)
        );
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
