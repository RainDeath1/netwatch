
package com.netwatch.topology.discovery;

import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.snmp.client.SnmpQueryClient;
import com.netwatch.topology.model.LldpNeighbor.Identifier;
import com.netwatch.topology.discovery.LldpNeighborResolver.Resolution;
import com.netwatch.topology.discovery.LldpNeighborResolver.ResolutionStatus;

import org.snmp4j.smi.Integer32;
import org.snmp4j.smi.OctetString;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
public class LldpTopologyDiscoveryService {

    private static final String CHASSIS_SUBTYPE =
            "1.0.8802.1.1.2.1.3.1.0";

    private static final String CHASSIS_ID =
            "1.0.8802.1.1.2.1.3.2.0";

    private final SnmpQueryClient client;
    private final LldpDiscoveryCollector collector;
    private final LldpNeighborResolver resolver;

    public LldpTopologyDiscoveryService(
            SnmpQueryClient client,
            LldpDiscoveryCollector collector,
            LldpNeighborResolver resolver) {

        this.client = client;
        this.collector = collector;
        this.resolver = resolver;
    }

    public List<ConfirmedLink> discover(
            ProbeTarget source,
            ProbeTarget target) throws IOException {

        if (source.deviceId() == null
                || target.deviceId() == null
                || Objects.equals(
                source.deviceId(),
                target.deviceId())) {

            throw new IllegalArgumentException(
                    "Two different devices are required"
            );
        }

        Identifier sourceChassis = readChassis(source);
        Identifier targetChassis = readChassis(target);

        if (sameChassis(sourceChassis, targetChassis)) {
            return List.of();
        }

        List<Resolution> forward = resolver.resolve(
                source.deviceId(),
                collector.discover(source)
        );

        List<Resolution> reverse = resolver.resolve(
                target.deviceId(),
                collector.discover(target)
        );

        Set<ConfirmedLink> confirmed =
                new LinkedHashSet<>();

        for (Resolution first : forward) {

            if (first.status() != ResolutionStatus.RESOLVED
                    || !source.deviceId().equals(
                    first.sourceDeviceId())
                    || !target.deviceId().equals(
                    first.targetDeviceId())
                    || first.sourceInterfaceId() == null
                    || first.targetInterfaceId() == null
                    || !sameChassis(
                    first.neighbor().remoteChassis(),
                    targetChassis)) {

                continue;
            }

            boolean reciprocal = reverse.stream()
                    .anyMatch(second ->
                            second.status()
                                    == ResolutionStatus.RESOLVED

                                    && Objects.equals(
                                    first.sourceDeviceId(),
                                    second.targetDeviceId())

                                    && Objects.equals(
                                    first.targetDeviceId(),
                                    second.sourceDeviceId())

                                    && Objects.equals(
                                    first.sourceInterfaceId(),
                                    second.targetInterfaceId())

                                    && Objects.equals(
                                    first.targetInterfaceId(),
                                    second.sourceInterfaceId())

                                    && sameChassis(
                                    second.neighbor().remoteChassis(),
                                    sourceChassis)
                    );

            if (reciprocal) {

                confirmed.add(
                        new ConfirmedLink(
                                first.sourceDeviceId(),
                                first.targetDeviceId(),
                                first.sourceInterfaceId(),
                                first.targetInterfaceId()
                        )
                );
            }
        }

        return List.copyOf(confirmed);
    }

    private Identifier readChassis(
            ProbeTarget target) throws IOException {

        var subtype = client.get(
                target,
                CHASSIS_SUBTYPE
        ).getVariable();

        var value = client.get(
                target,
                CHASSIS_ID
        ).getVariable();

        if (!(subtype instanceof Integer32 type)
                || type.getValue() < 1
                || type.getValue() > 7
                || !(value instanceof OctetString octets)
                || octets.getValue().length == 0) {

            throw new IOException(
                    "Invalid LLDP chassis identifier"
            );
        }

        return new Identifier(
                type.getValue(),
                HexFormat.of().formatHex(octets.getValue()),
                octets.toString()
        );
    }

    private boolean sameChassis(
            Identifier first,
            Identifier second) {

        return first != null
                && second != null
                && first.subtype() != null
                && first.subtype().equals(second.subtype())
                && first.hexValue() != null
                && !first.hexValue().isBlank()
                && first.hexValue().equalsIgnoreCase(
                second.hexValue()
        );
    }

    public record ConfirmedLink(
            Long sourceDeviceId,
            Long targetDeviceId,
            Long sourceInterfaceId,
            Long targetInterfaceId
    ) {
    }
}
