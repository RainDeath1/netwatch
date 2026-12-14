
package com.netwatch.topology.engine;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Component
public class RcaEngine {

    public List<CorrelationGroup> analyze(
            List<Failure> failures,
            List<Connection> connections,
            Duration correlationWindow) {

        Objects.requireNonNull(failures);
        Objects.requireNonNull(connections);
        Objects.requireNonNull(correlationWindow);

        if (correlationWindow.isNegative()
                || correlationWindow.isZero()) {

            throw new IllegalArgumentException(
                    "Correlation window must be positive"
            );
        }

        Map<Long, Set<Long>> graph = new HashMap<>();

        for (Connection connection : connections) {

            graph.computeIfAbsent(
                    connection.sourceDeviceId(),
                    ignored -> new HashSet<>()
            ).add(connection.targetDeviceId());

            graph.computeIfAbsent(
                    connection.targetDeviceId(),
                    ignored -> new HashSet<>()
            ).add(connection.sourceDeviceId());
        }

        List<Failure> remaining = new ArrayList<>(
                failures.stream()
                        .distinct()
                        .sorted(
                                Comparator
                                        .comparing(Failure::openedAt)
                                        .thenComparing(Failure::incidentId)
                        )
                        .toList()
        );

        List<CorrelationGroup> groups =
                new ArrayList<>();

        while (!remaining.isEmpty()) {

            Failure seed = remaining.getFirst();

            List<Failure> eligible = remaining.stream()
                    .filter(failure ->
                            Duration.between(
                                    seed.openedAt(),
                                    failure.openedAt()
                            ).compareTo(correlationWindow) <= 0
                    )
                    .toList();

            Set<Long> affectedDevices = new HashSet<>();

            for (Failure failure : eligible) {
                affectedDevices.add(failure.deviceId());
            }

            Set<Long> connectedDevices = new HashSet<>();

            Deque<Long> queue = new ArrayDeque<>();

            queue.add(seed.deviceId());

            connectedDevices.add(seed.deviceId());

            while (!queue.isEmpty()) {

                Long current = queue.removeFirst();

                for (Long neighbor : graph.getOrDefault(
                        current,
                        Set.of())) {

                    if (affectedDevices.contains(neighbor)
                            && connectedDevices.add(neighbor)) {

                        queue.addLast(neighbor);
                    }
                }
            }

            List<Failure> members = eligible.stream()
                    .filter(failure ->
                            connectedDevices.contains(
                                    failure.deviceId()
                            ))
                    .toList();

            boolean correlated =
                    connectedDevices.size() > 1;

            long earliestDeviceCount = members.stream()
                    .filter(failure ->
                            failure.openedAt().equals(
                                    seed.openedAt()
                            ))
                    .map(Failure::deviceId)
                    .distinct()
                    .count();

            Failure candidate =
                    correlated && earliestDeviceCount == 1
                            ? seed
                            : null;

            groups.add(
                    new CorrelationGroup(
                            candidate,
                            members,
                            correlated
                    )
            );

            remaining.removeAll(members);
        }

        return List.copyOf(groups);
    }

    public record Failure(
            Long incidentId,
            Long deviceId,
            Instant openedAt
    ) {
        public Failure {
            Objects.requireNonNull(incidentId);
            Objects.requireNonNull(deviceId);
            Objects.requireNonNull(openedAt);
        }
    }

    public record Connection(
            Long sourceDeviceId,
            Long targetDeviceId
    ) {
        public Connection {
            Objects.requireNonNull(sourceDeviceId);
            Objects.requireNonNull(targetDeviceId);
        }
    }

    public record CorrelationGroup(
            Failure rootCandidate,
            List<Failure> incidents,
            boolean correlated
    ) {
        public CorrelationGroup {
            incidents = List.copyOf(incidents);
        }
    }
}
