package com.netwatch.topology.engine;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Component
public class RcaEngine {
    private static final Comparator<Failure> ORDER = Comparator
            .comparing(Failure::openedAt).thenComparing(Failure::incidentId);

    public List<CorrelationGroup> analyze(List<Failure> failures, List<Connection> connections,
                                          Duration correlationWindow) {
        if (correlationWindow.isNegative() || correlationWindow.isZero()) {
            throw new IllegalArgumentException("Correlation window must be positive");
        }
        Map<Long, List<Hop>> graph = new HashMap<>();
        for (Connection link : connections) {
            graph.computeIfAbsent(link.sourceDeviceId(), k -> new ArrayList<>())
                    .add(new Hop(link.sourceInterfaceId(), link.targetDeviceId(), link.targetInterfaceId()));
            graph.computeIfAbsent(link.targetDeviceId(), k -> new ArrayList<>())
                    .add(new Hop(link.targetInterfaceId(), link.sourceDeviceId(), link.sourceInterfaceId()));
        }
        // Traverse incidents, not just devices. Two unrelated ports cannot bridge two faults.
        Map<Long, Set<Failure>> pending = new HashMap<>();
        List<Failure> ordered = failures.stream().distinct().sorted(ORDER).toList();
        for (Failure f : ordered) {
            pending.computeIfAbsent(f.deviceId(), k -> new LinkedHashSet<>()).add(f);
        }
        List<CorrelationGroup> groups = new ArrayList<>();
        for (Failure seed : ordered) {
            if (!pending.get(seed.deviceId()).remove(seed)) continue;
            var queue = new ArrayDeque<Failure>();
            queue.add(seed);
            List<Failure> members = new ArrayList<>();
            while (!queue.isEmpty()) {
                Failure f = queue.removeFirst();
                members.add(f);
                // Service symptoms may join local checks, but never connect two devices.
                if (!f.port()) {
                    enqueue(pending.get(f.deviceId()), queue, seed, correlationWindow,
                            next -> !next.port());
                }
                if (!f.network()) continue;
                for (Hop hop : graph.getOrDefault(f.deviceId(), List.of())) {
                    if (!f.matches(hop.localPort())) continue;
                    enqueue(pending.get(hop.peer()), queue, seed, correlationWindow,
                            next -> next.network() && next.matches(hop.peerPort()));
                }
            }
            members.sort(ORDER);
            boolean correlated = members.stream().anyMatch(f -> !f.deviceId().equals(seed.deviceId()));
            boolean uniqueFirst = members.stream().noneMatch(f -> f.openedAt().equals(seed.openedAt())
                    && !f.deviceId().equals(seed.deviceId()));
            Failure candidate = correlated && uniqueFirst ? members.stream()
                    .filter(f -> f.openedAt().equals(seed.openedAt()) && f.network())
                    .findFirst().orElse(null) : null;
            groups.add(new CorrelationGroup(candidate, members, correlated));
        }
        return List.copyOf(groups);
    }

    private static void enqueue(Set<Failure> pending, Queue<Failure> queue, Failure seed,
                                Duration window, java.util.function.Predicate<Failure> accepts) {
        if (pending == null) return;
        var it = pending.iterator();
        while (it.hasNext()) {
            Failure next = it.next();
            if (Duration.between(seed.openedAt(), next.openedAt()).compareTo(window) > 0) break;
            if (accepts.test(next)) {
                it.remove();
                queue.add(next);
            }
        }
    }

    private record Hop(Long localPort, Long peer, Long peerPort) {}

    public record Failure(Long incidentId, Long deviceId, Instant openedAt,
                          String kind, Long interfaceId, String interfaceName, String name) {
        public Failure(Long incidentId, Long deviceId, Instant openedAt) {
            this(incidentId, deviceId, openedAt, "ICMP", null, null, null);
        }

        public Failure {
            Objects.requireNonNull(incidentId);
            Objects.requireNonNull(deviceId);
            Objects.requireNonNull(openedAt);
            Objects.requireNonNull(kind);
        }

        private boolean port() { return "LINK_DOWN".equals(kind); }
        private boolean network() { return port() || "ICMP".equals(kind); }
        private boolean matches(Long endpoint) {
            return !port() || (interfaceId != null && interfaceId.equals(endpoint));
        }
    }

    public record Connection(Long sourceDeviceId, Long targetDeviceId,
                             Long sourceInterfaceId, Long targetInterfaceId) {
        public Connection(Long sourceDeviceId, Long targetDeviceId) {
            this(sourceDeviceId, targetDeviceId, null, null);
        }
        public Connection {
            Objects.requireNonNull(sourceDeviceId);
            Objects.requireNonNull(targetDeviceId);
        }
    }

    public record CorrelationGroup(Failure rootCandidate, List<Failure> incidents, boolean correlated) {
        public CorrelationGroup { incidents = List.copyOf(incidents); }
    }
}
