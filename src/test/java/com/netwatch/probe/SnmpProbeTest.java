
package com.netwatch.probe;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.enums.CheckType;

import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.protocol.snmp.SnmpProbe;
import com.netwatch.probe.security.ProbeTargetPolicy;
import org.junit.jupiter.api.Test;

import org.snmp4j.*;
import org.snmp4j.mp.StatusInformation;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;

import java.net.DatagramSocket;
import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.*;

class SnmpProbeTest {

    private final SnmpProbe probe =
            new SnmpProbe(
                    "test-community",
                    new ProbeTargetPolicy("127.0.0.1/32")
            );

    @Test
    void shouldReturnSnmpType() {

        assertEquals(CheckType.SNMP, probe.type());
    }

    @Test
    void shouldReceiveSnmpResponse() throws Exception {

        DefaultUdpTransportMapping transport =
                new DefaultUdpTransportMapping(
                        new UdpAddress("127.0.0.1/0")
                );

        try (Snmp agent = new Snmp(transport)) {

            agent.addCommandResponder(
                    new CommandResponder() {

                        @Override
                        public <A extends Address> void processPdu(
                                CommandResponderEvent<A> event) {

                            PDU request = event.getPDU();

                            if (request == null
                                    || request.getType() != PDU.GET) {

                                return;
                            }

                            PDU response = new PDU();

                            response.setType(PDU.RESPONSE);

                            response.setRequestID(
                                    request.getRequestID()
                            );

                            response.add(
                                    new VariableBinding(
                                            new OID("1.3.6.1.2.1.1.3.0"),
                                            new TimeTicks(123456)
                                    )
                            );

                            try {

                                event.getMessageDispatcher()
                                        .returnResponsePdu(
                                                event.getMessageProcessingModel(),
                                                event.getSecurityModel(),
                                                event.getSecurityName(),
                                                event.getSecurityLevel(),
                                                response,
                                                event.getMaxSizeResponsePDU(),
                                                event.getStateReference(),
                                                new StatusInformation()
                                        );

                                event.setProcessed(true);

                            } catch (MessageException exception) {

                                throw new IllegalStateException(
                                        exception
                                );
                            }
                        }
                    });

            agent.listen();

            int port = transport
                    .getListenAddress()
                    .getPort();

            ProbeResult result = probe.execute(
                    new ProbeTarget(
                            "127.0.0.1",
                            port,
                            null,
                            3000
                    )
            );

            assertEquals(
                    CheckStatus.UP,
                    result.status(),
                    result.errorMessage()
            );

            assertNotNull(result.durationMs());
            assertNull(result.errorMessage());
        }
    }

    @Test
    void shouldReturnDownWhenNoResponse() throws Exception {

        try (DatagramSocket socket = new DatagramSocket(
                new InetSocketAddress("127.0.0.1", 0))) {

            ProbeResult result = probe.execute(
                    new ProbeTarget(
                            "127.0.0.1",
                            socket.getLocalPort(),
                            null,
                            500
                    )
            );

            assertEquals(CheckStatus.DOWN, result.status());
            assertEquals(
                    "SNMP request timed out",
                    result.errorMessage()
            );
        }
    }

    @Test
    void shouldRejectUnauthorizedTarget() {

        ProbeResult result = probe.execute(
                new ProbeTarget(
                        "192.168.56.20",
                        161,
                        null,
                        3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }

    @Test
    void shouldRejectInvalidPort() {

        ProbeResult result = probe.execute(
                new ProbeTarget(
                        "127.0.0.1",
                        null,
                        null,
                        3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }

    @Test
    void shouldRejectMissingCommunity() {

        SnmpProbe unconfiguredProbe = new SnmpProbe(
                "",
                new ProbeTargetPolicy("127.0.0.1/32")
        );

        ProbeResult result = unconfiguredProbe.execute(
                new ProbeTarget(
                        "127.0.0.1",
                        161,
                        null,
                        3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());

        assertEquals(
                "SNMP community is not configured",
                result.errorMessage()
        );
    }
}
