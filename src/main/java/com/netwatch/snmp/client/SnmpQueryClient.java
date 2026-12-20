package com.netwatch.snmp.client;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpCredentials;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.repository.SnmpProfileRepository;
import com.netwatch.snmp.security.SnmpCredentialsResolver;

import org.snmp4j.*;
import org.snmp4j.event.ResponseEvent;
import org.snmp4j.mp.MPv3;
import org.snmp4j.mp.SnmpConstants;
import org.snmp4j.security.*;
import org.snmp4j.smi.*;
import org.snmp4j.transport.DefaultUdpTransportMapping;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class SnmpQueryClient {

    private static final int MAX_REPETITIONS = 20;

    private static final int MAX_WALK_REQUESTS = 128;

    private static final int MAX_WALK_RESULTS = 2048;

    private static final long MAX_WALK_DURATION_MS = 60000;

    // Preserve the existing IOException / runtime exception contracts for other callers.
    public static final class OidUnavailableException extends IOException {
        public OidUnavailableException(String oid) {
            super("Requested OID is unavailable: " + oid);
        }
    }

    public static final class TargetNotAllowedException extends IllegalArgumentException {
        public TargetNotAllowedException() {
            super("SNMP target is not allowed");
        }
    }

    public static final class ConfigurationException extends IllegalStateException {
        public ConfigurationException(String message) {
            super(message);
        }
    }

    private final ProbeTargetPolicy targetPolicy;
    private final SnmpProfileRepository profileRepository;
    private final SnmpCredentialsResolver credentialsResolver;

    public SnmpQueryClient(
            ProbeTargetPolicy targetPolicy,
            SnmpProfileRepository profileRepository,
            SnmpCredentialsResolver credentialsResolver) {

        this.targetPolicy = targetPolicy;
        this.profileRepository = profileRepository;
        this.credentialsResolver = credentialsResolver;
    }

    public VariableBinding get(
            ProbeTarget target,
            String oid) throws IOException {

        validateTarget(target);

        OID requestedOid = parseOid(oid);

        SnmpCredentials credentials =
                resolveCredentials(target);

        Target<UdpAddress> snmpTarget =
                createTarget(target, credentials);

        try (Snmp snmp = createSession(credentials)) {

            snmp.listen();

            PDU request = createPdu(credentials);

            request.setType(PDU.GET);

            request.add(
                    new VariableBinding(requestedOid)
            );

            ResponseEvent<UdpAddress> event =
                    snmp.get(request, snmpTarget);

            PDU response = validateResponse(event);

            if (response.size() != 1) {

                throw new IOException(
                        "Unexpected SNMP response size"
                );
            }

            VariableBinding binding = response.get(0);

            if (!requestedOid.equals(binding.getOid())) {
                throw new IOException("Unexpected SNMP response OID");
            }

            if (binding.isException()) {
                int syntax = binding.getVariable().getSyntax();
                if (syntax == SMIConstants.EXCEPTION_NO_SUCH_OBJECT
                        || syntax == SMIConstants.EXCEPTION_NO_SUCH_INSTANCE) {
                    throw new OidUnavailableException(requestedOid.toString());
                }
                throw new IOException("Requested OID is unavailable");
            }

            return binding;
        }
    }


    public List<VariableBinding> walk(
            ProbeTarget target,
            String rootOid) throws IOException {

        validateTarget(target);

        OID root = parseOid(rootOid);

        SnmpCredentials credentials =
                resolveCredentials(target);

        Target<UdpAddress> snmpTarget =
                createTarget(target, credentials);

        List<VariableBinding> results =
                new ArrayList<>();

        OID cursor = new OID(root);

        long startedAt = System.nanoTime();

        try (Snmp snmp = createSession(credentials)) {

            snmp.listen();

            for (int requestNumber = 0;
                 requestNumber < MAX_WALK_REQUESTS;
                 requestNumber++) {

                long elapsedMs =
                        TimeUnit.NANOSECONDS.toMillis(
                                System.nanoTime() - startedAt
                        );

                long remainingMs =
                        MAX_WALK_DURATION_MS - elapsedMs;

                if (remainingMs <= 0) {

                    throw new IOException(
                            "SNMP walk time limit exceeded"
                    );
                }

                snmpTarget.setTimeout(
                        Math.min(
                                target.timeoutMs(),
                                remainingMs
                        )
                );

                PDU request = createPdu(credentials);

                request.setType(PDU.GETBULK);

                request.setNonRepeaters(0);

                request.setMaxRepetitions(
                        MAX_REPETITIONS
                );

                request.add(
                        new VariableBinding(cursor)
                );

                ResponseEvent<UdpAddress> event =
                        snmp.getBulk(request, snmpTarget);

                PDU response = validateResponse(event);

                if (response.size() == 0) {

                    throw new IOException(
                            "Empty SNMP walk response"
                    );
                }

                for (int i = 0; i < response.size(); i++) {

                    VariableBinding binding =
                            response.get(i);

                    if (binding.isException()) {

                        if (binding.getVariable().getSyntax()
                                == SMIConstants
                                .EXCEPTION_END_OF_MIB_VIEW) {

                            return List.copyOf(results);
                        }

                        throw new IOException(
                                "SNMP walk returned exception"
                        );
                    }

                    OID currentOid = binding.getOid();

                    if (!currentOid.startsWith(root)) {

                        return List.copyOf(results);
                    }

                    if (currentOid.compareTo(cursor) <= 0) {

                        throw new IOException(
                                "Non-increasing OID in SNMP walk"
                        );
                    }

                    if (results.size() >= MAX_WALK_RESULTS) {

                        throw new IOException(
                                "SNMP walk result limit exceeded"
                        );
                    }

                    results.add(binding);

                    cursor = new OID(currentOid);
                }
            }

            throw new IOException(
                    "SNMP walk request limit exceeded"
            );
        }
    }


    private void validateTarget(ProbeTarget target) {

        if (target == null || target.deviceId() == null) {

            throw new IllegalArgumentException(
                    "SNMP device ID is required"
            );
        }

        if (target.host() == null
                || !targetPolicy.isAllowed(target.host())) {

            throw new TargetNotAllowedException();
        }

        if (target.port() == null
                || target.port() < 1
                || target.port() > 65535) {

            throw new IllegalArgumentException(
                    "Invalid SNMP port"
            );
        }

        if (target.timeoutMs() < 100
                || target.timeoutMs() > 60000) {

            throw new IllegalArgumentException(
                    "Invalid SNMP timeout"
            );
        }
    }

    private OID parseOid(String value) {

        if (value == null
                || value.length() > 1408
                || !value.matches(
                "\\.?[0-9]+(\\.[0-9]+)+"
        )) {

            throw new IllegalArgumentException(
                    "Invalid SNMP OID"
            );
        }

        String normalized = value.startsWith(".")
                ? value.substring(1)
                : value;

        OID oid = new OID(normalized);

        if (!oid.isValid()) {

            throw new IllegalArgumentException(
                    "Invalid SNMP OID"
            );
        }

        return oid;
    }

    private SnmpCredentials resolveCredentials(
            ProbeTarget target) {

        SnmpProfile profile = profileRepository
                .findByDeviceId(target.deviceId())
                .orElseThrow(() ->
                        new ConfigurationException("SNMP profile is not configured")
                );

        if (!profile.enabled()) {

            throw new ConfigurationException("SNMP profile is disabled");
        }

        return credentialsResolver.resolve(profile)
                .orElseThrow(() ->
                        new ConfigurationException("SNMP credentials are not configured")
                );
    }

    private Snmp createSession(
            SnmpCredentials credentials)
            throws IOException {

        if (credentials.version() == SnmpVersion.V2C) {

            return new Snmp(
                    new DefaultUdpTransportMapping()
            );
        }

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

        OctetString localEngineId = new OctetString(
                MPv3.createLocalEngineID()
        );

        USM usm = new USM(
                protocols,
                localEngineId,
                0
        );

        OctetString username =
                new OctetString(credentials.username());

        usm.addUser(
                new UsmUser(
                        username,
                        AuthHMAC192SHA256.ID,
                        new OctetString(
                                credentials.authPassword()
                        ),
                        PrivAES128.ID,
                        new OctetString(
                                credentials.privPassword()
                        )
                )
        );

        MessageDispatcherImpl dispatcher =
                new MessageDispatcherImpl();

        dispatcher.addMessageProcessingModel(
                new MPv3(usm)
        );

        return new Snmp(
                dispatcher,
                new DefaultUdpTransportMapping()
        );
    }

    private Target<UdpAddress> createTarget(
            ProbeTarget target,
            SnmpCredentials credentials) {

        UdpAddress address = new UdpAddress(
                target.host() + "/" + target.port()
        );

        Target<UdpAddress> snmpTarget;

        if (credentials.version() == SnmpVersion.V2C) {

            CommunityTarget<UdpAddress> communityTarget =
                    new CommunityTarget<>();

            communityTarget.setCommunity(
                    new OctetString(
                            credentials.community()
                    )
            );

            communityTarget.setVersion(
                    SnmpConstants.version2c
            );

            snmpTarget = communityTarget;

        } else {

            UserTarget<UdpAddress> userTarget =
                    new UserTarget<>();

            userTarget.setVersion(
                    SnmpConstants.version3
            );

            userTarget.setSecurityName(
                    new OctetString(
                            credentials.username()
                    )
            );

            userTarget.setSecurityLevel(
                    SecurityLevel.AUTH_PRIV
            );

            userTarget.setSecurityModel(
                    SecurityModel.SECURITY_MODEL_USM
            );

            snmpTarget = userTarget;
        }

        snmpTarget.setAddress(address);
        snmpTarget.setTimeout(target.timeoutMs());
        snmpTarget.setRetries(0);

        return snmpTarget;
    }

    private PDU createPdu(
            SnmpCredentials credentials) {

        if (credentials.version() == SnmpVersion.V3) {

            return new ScopedPDU();
        }

        return new PDU();
    }

    private PDU validateResponse(
            ResponseEvent<UdpAddress> event)
            throws IOException {

        if (event != null && event.getError() != null) {

            throw new IOException(
                    "SNMP request execution failed"
            );
        }

        if (event == null
                || event.getResponse() == null) {

            throw new IOException(
                    "SNMP request timed out"
            );
        }

        PDU response = event.getResponse();

        if (response.getType() == PDU.REPORT) {

            throw new IOException(
                    "SNMP security report received"
            );
        }

        if (response.getType() != PDU.RESPONSE) {

            throw new IOException(
                    "Unexpected SNMP response"
            );
        }

        if (response.getErrorStatus() != PDU.noError) {

            throw new IOException(
                    "SNMP response error: "
                            + response.getErrorStatus()
            );
        }

        return response;
    }
}
