
package com.netwatch.probe.protocol.snmp;

import com.netwatch.monitoring.enums.CheckType;

import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;
import com.netwatch.probe.protocol.Probe;
import org.snmp4j.CommunityTarget;
import org.snmp4j.PDU;
import org.snmp4j.Snmp;
import org.snmp4j.event.ResponseEvent;
import org.snmp4j.mp.SnmpConstants;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

@Component
public class SnmpProbe implements Probe {

    private static final OID SYS_UP_TIME =
            new OID("1.3.6.1.2.1.1.3.0");

    private final String community;
    private final ProbeTargetPolicy targetPolicy;

    public SnmpProbe(
            @Value("${netwatch.snmp.community:}")
            String community,
            ProbeTargetPolicy targetPolicy) {

        this.community = community;
        this.targetPolicy = targetPolicy;
    }

    @Override
    public CheckType type() {
        return CheckType.SNMP;
    }

    @Override
    public ProbeResult execute(ProbeTarget target) {

        if (!targetPolicy.isAllowed(target.host())) {

            return ProbeResult.unknown(
                    "Target is not allowed"
            );
        }

        if (target.port() == null
                || target.port() < 1
                || target.port() > 65535) {

            return ProbeResult.unknown(
                    "Invalid SNMP port"
            );
        }

        if (target.timeoutMs() < 100
                || target.timeoutMs() > 60000) {

            return ProbeResult.unknown(
                    "Invalid timeout"
            );
        }

        if (community == null || community.isBlank()) {

            return ProbeResult.unknown(
                    "SNMP community is not configured"
            );
        }

        long startedAt = System.nanoTime();

        try (Snmp snmp = new Snmp(
                new DefaultUdpTransportMapping())) {

            snmp.listen();

            CommunityTarget<UdpAddress> snmpTarget =
                    new CommunityTarget<>();

            snmpTarget.setAddress(
                    new UdpAddress(
                            target.host() + "/" + target.port()
                    )
            );

            snmpTarget.setCommunity(
                    new OctetString(community)
            );

            snmpTarget.setVersion(
                    SnmpConstants.version2c
            );

            snmpTarget.setTimeout(target.timeoutMs());
            snmpTarget.setRetries(0);

            PDU request = new PDU();

            request.setType(PDU.GET);

            request.add(
                    new VariableBinding(SYS_UP_TIME)
            );

            ResponseEvent<UdpAddress> event =
                    snmp.get(request, snmpTarget);

            if (event != null && event.getError() != null) {

                return ProbeResult.unknown(
                        "SNMP request execution failed"
                );
            }

            if (event == null || event.getResponse() == null) {

                return ProbeResult.down(
                        "SNMP request timed out"
                );
            }

            PDU response = event.getResponse();

            if (response.getErrorStatus() != PDU.noError) {

                return ProbeResult.down(
                        "SNMP response error: "
                                + response.getErrorStatus()
                );
            }

            if (response.size() == 0) {

                return ProbeResult.down(
                        "Empty SNMP response"
                );
            }

            VariableBinding binding = response.get(0);

            if (!SYS_UP_TIME.equals(binding.getOid())
                    || !(binding.getVariable()
                    instanceof TimeTicks)) {

                return ProbeResult.down(
                        "Invalid sysUpTime response"
                );
            }

            long durationMs = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedAt
            );

            return ProbeResult.up(durationMs);

        } catch (IOException exception) {

            return ProbeResult.unknown(
                    "SNMP check execution failed"
            );

        } catch (RuntimeException exception) {

            return ProbeResult.unknown(
                    "Unable to process SNMP response"
            );
        }
    }
}
