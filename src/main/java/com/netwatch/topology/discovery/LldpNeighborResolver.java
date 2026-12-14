
package com.netwatch.topology.discovery;

import com.netwatch.topology.model.LldpNeighbor;
import com.netwatch.topology.model.LldpNeighbor.Identifier;
import com.netwatch.topology.model.TopologyNode;
import com.netwatch.topology.repository.TopologyRepository;
import com.netwatch.topology.repository.TopologyRepository.InterfaceIdentity;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
public class LldpNeighborResolver {

    private static final int MAC_ADDRESS = 3;

    private static final int INTERFACE_NAME = 5;

    private final TopologyRepository repository;

    public LldpNeighborResolver(
            TopologyRepository repository) {

        this.repository = repository;
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public List<Resolution> resolve(
            Long sourceDeviceId,
            List<LldpNeighbor> neighbors) {

        Objects.requireNonNull(sourceDeviceId);
        Objects.requireNonNull(neighbors);

        if (neighbors.isEmpty()) {
            return List.of();
        }

        List<TopologyNode> nodes =
                repository.findNodes();

        List<InterfaceIdentity> interfaces =
                repository.findInterfaceIdentities();

        return neighbors.stream()
                .map(neighbor -> resolveNeighbor(
                        sourceDeviceId,
                        neighbor,
                        nodes,
                        interfaces
                ))
                .toList();
    }

    private Resolution resolveNeighbor(
            Long sourceDeviceId,
            LldpNeighbor neighbor,
            List<TopologyNode> nodes,
            List<InterfaceIdentity> interfaces) {

        TopologyNode source = nodes.stream()
                .filter(node ->
                        sourceDeviceId.equals(node.id()))
                .findFirst()
                .orElse(null);

        if (source == null) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.SOURCE_DEVICE_NOT_FOUND
            );
        }

        if (!source.enabled()) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.DEVICE_DISABLED
            );
        }

        if (!hasIdentifier(neighbor.remoteChassis())) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.INVALID_CHASSIS_ID
            );
        }

        String remoteName =
                normalizeName(neighbor.remoteSystemName());

        if (remoteName == null) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.REMOTE_DEVICE_NOT_FOUND
            );
        }

        List<TopologyNode> remoteDevices = nodes.stream()
                .filter(node -> remoteName.equals(
                        normalizeName(node.name())
                ))
                .toList();

        if (remoteDevices.isEmpty()) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.REMOTE_DEVICE_NOT_FOUND
            );
        }

        if (remoteDevices.size() > 1) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.AMBIGUOUS_DEVICE
            );
        }

        TopologyNode remote = remoteDevices.getFirst();

        if (sourceDeviceId.equals(remote.id())) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.SELF_LINK
            );
        }

        if (!remote.enabled()) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.DEVICE_DISABLED
            );
        }

        List<InterfaceIdentity> sourceMatches =
                findMatchingInterfaces(
                        sourceDeviceId,
                        neighbor.localPort(),
                        interfaces
                );

        if (sourceMatches.isEmpty()) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.LOCAL_INTERFACE_NOT_FOUND
            );
        }

        if (sourceMatches.size() > 1) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.AMBIGUOUS_INTERFACE
            );
        }

        List<InterfaceIdentity> targetMatches =
                findMatchingInterfaces(
                        remote.id(),
                        neighbor.remotePort(),
                        interfaces
                );

        if (targetMatches.isEmpty()) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.REMOTE_INTERFACE_NOT_FOUND
            );
        }

        if (targetMatches.size() > 1) {
            return unresolved(
                    sourceDeviceId, neighbor,
                    ResolutionStatus.AMBIGUOUS_INTERFACE
            );
        }

        return new Resolution(
                neighbor,
                sourceDeviceId,
                sourceMatches.getFirst().id(),
                remote.id(),
                targetMatches.getFirst().id(),
                ResolutionStatus.RESOLVED
        );
    }

    private List<InterfaceIdentity> findMatchingInterfaces(
            Long deviceId,
            Identifier identifier,
            List<InterfaceIdentity> interfaces) {

        if (identifier == null
                || identifier.subtype() == null) {

            return List.of();
        }

        return interfaces.stream()
                .filter(item ->
                        deviceId.equals(item.deviceId()))
                .filter(item ->
                        matches(identifier, item))
                .toList();
    }

    private boolean matches(
            Identifier identifier,
            InterfaceIdentity item) {

        return switch (identifier.subtype()) {

            case INTERFACE_NAME ->
                    identifier.displayValue() != null
                            && !identifier.displayValue().isBlank()
                            && identifier.displayValue()
                            .equals(item.name());

            case MAC_ADDRESS -> {

                String expected =
                        normalizeMac(identifier.hexValue());

                String actual =
                        normalizeMac(item.macAddress());

                yield expected != null
                        && expected.equals(actual);
            }

            default -> false;
        };
    }

    private static boolean hasIdentifier(
            Identifier identifier) {

        return identifier != null
                && identifier.hexValue() != null
                && !identifier.hexValue().isBlank();
    }

    private static String normalizeName(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.strip()
                .toLowerCase(Locale.ROOT);
    }

    private static String normalizeMac(String value) {

        if (value == null) {
            return null;
        }

        String normalized = value.strip()
                .replace(":", "")
                .replace("-", "")
                .replace(".", "")
                .toLowerCase(Locale.ROOT);

        if (!normalized.matches("[0-9a-f]{12}")
                || normalized.equals("000000000000")
                || normalized.equals("ffffffffffff")) {

            return null;
        }

        return normalized;
    }

    private Resolution unresolved(
            Long sourceDeviceId,
            LldpNeighbor neighbor,
            ResolutionStatus status) {

        return new Resolution(
                neighbor,
                sourceDeviceId,
                null,
                null,
                null,
                status
        );
    }

    public record Resolution(
            LldpNeighbor neighbor,
            Long sourceDeviceId,
            Long sourceInterfaceId,
            Long targetDeviceId,
            Long targetInterfaceId,
            ResolutionStatus status
    ) {
    }

    public enum ResolutionStatus {

        RESOLVED,

        SOURCE_DEVICE_NOT_FOUND,

        REMOTE_DEVICE_NOT_FOUND,

        LOCAL_INTERFACE_NOT_FOUND,

        REMOTE_INTERFACE_NOT_FOUND,

        AMBIGUOUS_DEVICE,

        AMBIGUOUS_INTERFACE,

        DEVICE_DISABLED,

        INVALID_CHASSIS_ID,

        SELF_LINK
    }
}
