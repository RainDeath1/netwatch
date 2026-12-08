
package com.netwatch.probe.protocol.snmp;

import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;

import org.snmp4j.*;
import org.snmp4j.event.ResponseEvent;
import org.snmp4j.mp.MPv3;
import org.snmp4j.mp.SnmpConstants;
import org.snmp4j.security.*;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public class SnmpV3Client {

    private static final OID SYS_UP_TIME =
            new OID("1.3.6.1.2.1.1.3.0");

    private final String username;
    private final String authPassword;
    private final String privPassword;

    public SnmpV3Client(
            String username,
            String authPassword,
            String privPassword) {

        this.username = username;
        this.authPassword = authPassword;
        this.privPassword = privPassword;
    }

    ProbeResult execute(ProbeTarget target) {

        if (username == null || username.isBlank()) {

            return ProbeResult.unknown(
                    "SNMPv3 username is not configured"
            );
        }

        if (authPassword == null
                || authPassword.length() < 8
                || privPassword == null
                || privPassword.length() < 8) {

            return ProbeResult.unknown(
                    "Invalid SNMPv3 credentials"
            );
        }

        long startedAt = System.nanoTime();

        try {

            SecurityProtocols protocols =
                    new SecurityProtocols(
                            SecurityProtocols
                                    .SecurityProtocolSet.none
                    );

            protocols.addAuthenticationProtocol(
                    new AuthHMAC192SHA256()
            );

            protocols.addPrivacyProtocol(
                    new PrivAES128()
            );

            OctetString engineId = new OctetString(
                    MPv3.createLocalEngineID(
                            new OctetString(
                                    UUID.randomUUID().toString()
                                            .substring(0, 20)
                            )
                    )
            );

            USM usm = new USM(
                    protocols,
                    engineId,
                    0
            );

            OctetString securityName =
                    new OctetString(username);

            usm.addUser(
                    new UsmUser(
                            securityName,
                            AuthHMAC192SHA256.ID,
                            new OctetString(authPassword),
                            PrivAES128.ID,
                            new OctetString(privPassword)
                    )
            );

            MessageDispatcher dispatcher =
                    new MessageDispatcherImpl();

            dispatcher.addMessageProcessingModel(
                    new MPv3(usm)
            );

            try (Snmp snmp = new Snmp(
                    dispatcher,
                    new DefaultUdpTransportMapping())) {

                snmp.listen();

                UserTarget<UdpAddress> snmpTarget =
                        new UserTarget<>();

                snmpTarget.setAddress(
                        new UdpAddress(
                                target.host()
                                        + "/"
                                        + target.port()
                        )
                );

                snmpTarget.setVersion(
                        SnmpConstants.version3
                );

                snmpTarget.setSecurityName(securityName);

                snmpTarget.setSecurityLevel(
                        SecurityLevel.AUTH_PRIV
                );

                snmpTarget.setTimeout(target.timeoutMs());
                snmpTarget.setRetries(0);

                ScopedPDU request = new ScopedPDU();

                request.setType(PDU.GET);

                request.add(
                        new VariableBinding(SYS_UP_TIME)
                );

                ResponseEvent<UdpAddress> event =
                        snmp.get(request, snmpTarget);

                if (event != null
                        && event.getError() != null) {

                    return ProbeResult.unknown(
                            "SNMPv3 request execution failed"
                    );
                }

                if (event == null
                        || event.getResponse() == null) {

                    return ProbeResult.down(
                            "SNMPv3 request timed out"
                    );
                }

                PDU response = event.getResponse();

                if (response.getType() == PDU.REPORT) {

                    return ProbeResult.unknown(
                            "SNMPv3 security or engine error"
                    );
                }

                if (response.getType() != PDU.RESPONSE) {

                    return ProbeResult.unknown(
                            "Unexpected SNMPv3 response type"
                    );
                }

                if (response.getErrorStatus()
                        != PDU.noError) {

                    return ProbeResult.down(
                            "SNMPv3 response error: "
                                    + response.getErrorStatus()
                    );
                }

                if (response.size() == 0) {

                    return ProbeResult.down(
                            "Empty SNMPv3 response"
                    );
                }

                VariableBinding binding = response.get(0);

                if (!SYS_UP_TIME.equals(binding.getOid())
                        || !(binding.getVariable()
                        instanceof TimeTicks)) {

                    return ProbeResult.down(
                            "Invalid SNMPv3 sysUpTime response"
                    );
                }

                long durationMs =
                        TimeUnit.NANOSECONDS.toMillis(
                                System.nanoTime() - startedAt
                        );

                return ProbeResult.up(durationMs);
            }

        } catch (IOException | RuntimeException exception) {

            return ProbeResult.unknown(
                    "SNMPv3 check execution failed"
            );
        }
    }
}
