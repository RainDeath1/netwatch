
package com.netwatch.probe.protocol.snmp;

import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;
import com.netwatch.probe.protocol.Probe;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpCredentials;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;
import com.netwatch.snmp.security.SnmpCredentialsResolver;

import org.snmp4j.CommunityTarget;
import org.snmp4j.PDU;
import org.snmp4j.Snmp;
import org.snmp4j.event.ResponseEvent;
import org.snmp4j.mp.SnmpConstants;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Component
public class SnmpProbe implements Probe {

    private static final OID SYS_UP_TIME =
            new OID("1.3.6.1.2.1.1.3.0");

    private final ProbeTargetPolicy targetPolicy;

    private final SnmpProfileRepository profileRepository;
    private final SnmpCredentialsResolver credentialsResolver;

    private final String legacyCommunity;
    private final String legacyVersion;
    private final SnmpV3Client legacyV3Client;

    // Конструктор для Spring Boot
    @Autowired
    public SnmpProbe(
            ProbeTargetPolicy targetPolicy,
            SnmpProfileRepository profileRepository,
            SnmpCredentialsResolver credentialsResolver) {

        this.targetPolicy = targetPolicy;
        this.profileRepository = profileRepository;
        this.credentialsResolver = credentialsResolver;

        this.legacyCommunity = null;
        this.legacyVersion = null;
        this.legacyV3Client = null;
    }

    // Совместимость с существующими тестами SNMPv2c
    public SnmpProbe(
            String community,
            ProbeTargetPolicy targetPolicy) {

        this(
                community,
                targetPolicy,
                "v2c",
                "",
                "",
                ""
        );
    }

    // Совместимость с существующими тестами SNMPv3
    public SnmpProbe(
            String community,
            ProbeTargetPolicy targetPolicy,
            String version,
            String username,
            String authPassword,
            String privPassword) {

        this.targetPolicy = targetPolicy;

        this.profileRepository = null;
        this.credentialsResolver = null;

        this.legacyCommunity = community;
        this.legacyVersion = version;

        this.legacyV3Client = new SnmpV3Client(
                username,
                authPassword,
                privPassword
        );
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

        if (profileRepository == null) {

            return executeLegacy(target);
        }

        if (target.deviceId() == null) {

            return ProbeResult.unknown(
                    "SNMP device ID is required"
            );
        }

        return executeWithProfile(target);
    }

    private ProbeResult executeWithProfile(
            ProbeTarget target) {

        Optional<SnmpProfile> optionalProfile =
                profileRepository.findByDeviceId(
                        target.deviceId()
                );

        if (optionalProfile.isEmpty()) {

            return ProbeResult.unknown(
                    "SNMP profile is not configured"
            );
        }

        SnmpProfile profile = optionalProfile.get();

        if (!profile.enabled()) {

            return ProbeResult.unknown(
                    "SNMP profile is disabled"
            );
        }

        Optional<SnmpCredentials> optionalCredentials =
                credentialsResolver.resolve(profile);

        if (optionalCredentials.isEmpty()) {

            return ProbeResult.unknown(
                    "SNMP credentials are not configured"
            );
        }

        SnmpCredentials credentials =
                optionalCredentials.get();

        if (credentials.version() == SnmpVersion.V2C) {

            return executeV2c(
                    target,
                    credentials.community()
            );
        }

        if (credentials.version() == SnmpVersion.V3) {

            SnmpV3Client client = new SnmpV3Client(
                    credentials.username(),
                    credentials.authPassword(),
                    credentials.privPassword()
            );

            return client.execute(target);
        }

        return ProbeResult.unknown(
                "Unsupported SNMP version"
        );
    }

    private ProbeResult executeLegacy(
            ProbeTarget target) {

        if ("v3".equalsIgnoreCase(legacyVersion)) {

            return legacyV3Client.execute(target);
        }

        if ("v2c".equalsIgnoreCase(legacyVersion)) {

            return executeV2c(
                    target,
                    legacyCommunity
            );
        }

        return ProbeResult.unknown(
                "Unsupported SNMP version"
        );
    }

    private ProbeResult executeV2c(
            ProbeTarget target,
            String community) {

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

            if (event == null
                    || event.getResponse() == null) {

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
