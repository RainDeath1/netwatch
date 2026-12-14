
package com.netwatch.topology.engine;

import com.netwatch.topology.engine.RcaEngine.Connection;
import com.netwatch.topology.engine.RcaEngine.Failure;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RcaEngineTest {

    private final RcaEngine engine = new RcaEngine();

    private static final Instant START =
            Instant.parse("2026-12-13T10:00:00Z");

    private static final Duration WINDOW =
            Duration.ofSeconds(60);

    @Test
    void shouldCorrelateConnectedDeviceFailures() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 8, 5),
                        failure(3, 9, 10)
                ),
                List.of(
                        connection(7, 8),
                        connection(7, 9)
                ),
                WINDOW
        );

        assertEquals(1, groups.size());

        var group = groups.getFirst();

        assertTrue(group.correlated());

        assertEquals(3, group.incidents().size());

        assertEquals(
                7L,
                group.rootCandidate().deviceId()
        );

        assertEquals(
                1L,
                group.rootCandidate().incidentId()
        );
    }

    @Test
    void shouldSeparateDisconnectedFailures() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 8, 5)
                ),
                List.of(),
                WINDOW
        );

        assertEquals(2, groups.size());

        assertFalse(groups.getFirst().correlated());

        assertNull(groups.getFirst().rootCandidate());
    }

    @Test
    void shouldSeparateFailuresOutsideTimeWindow() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 8, 120)
                ),
                List.of(connection(7, 8)),
                WINDOW
        );

        assertEquals(2, groups.size());
    }

    @Test
    void shouldIncludeTimeWindowBoundary() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 8, 60)
                ),
                List.of(connection(7, 8)),
                WINDOW
        );

        assertEquals(1, groups.size());

        assertTrue(groups.getFirst().correlated());
    }

    @Test
    void shouldCorrelateFailureChain() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 8, 5),
                        failure(3, 9, 10)
                ),
                List.of(
                        connection(7, 8),
                        connection(8, 9)
                ),
                WINDOW
        );

        assertEquals(1, groups.size());

        assertEquals(
                3,
                groups.getFirst().incidents().size()
        );
    }

    @Test
    void shouldNotTraverseUnaffectedDevice() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 9, 5)
                ),
                List.of(
                        connection(7, 8),
                        connection(8, 9)
                ),
                WINDOW
        );

        assertEquals(2, groups.size());
    }

    @Test
    void shouldHandleCircularTopology() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 8, 5),
                        failure(3, 9, 10)
                ),
                List.of(
                        connection(7, 8),
                        connection(8, 9),
                        connection(9, 7)
                ),
                WINDOW
        );

        assertEquals(1, groups.size());

        assertEquals(
                3,
                groups.getFirst().incidents().size()
        );
    }

    @Test
    void shouldSelectEarliestFailureRegardlessOfOrder() {

        var groups = engine.analyze(
                List.of(
                        failure(3, 9, 15),
                        failure(2, 8, 10),
                        failure(1, 7, 0)
                ),
                List.of(
                        connection(7, 8),
                        connection(8, 9)
                ),
                WINDOW
        );

        assertEquals(
                1L,
                groups.getFirst()
                        .rootCandidate()
                        .incidentId()
        );
    }

    @Test
    void shouldNotGuessRootForSimultaneousFailures() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 8, 0)
                ),
                List.of(connection(7, 8)),
                WINDOW
        );

        assertEquals(1, groups.size());

        assertTrue(groups.getFirst().correlated());

        assertNull(groups.getFirst().rootCandidate());
    }

    @Test
    void shouldReturnEmptyWithoutFailures() {

        assertTrue(
                engine.analyze(
                        List.of(),
                        List.of(connection(7, 8)),
                        WINDOW
                ).isEmpty()
        );
    }

    @Test
    void shouldRejectInvalidCorrelationWindow() {

        assertThrows(
                IllegalArgumentException.class,
                () -> engine.analyze(
                        List.of(),
                        List.of(),
                        Duration.ZERO
                )
        );
    }

    @Test
    void shouldGroupMultipleIncidentsOfSameDevice() {

        var groups = engine.analyze(
                List.of(
                        failure(1, 7, 0),
                        failure(2, 7, 5)
                ),
                List.of(),
                WINDOW
        );

        assertEquals(1, groups.size());

        assertEquals(
                2,
                groups.getFirst().incidents().size()
        );

        assertFalse(groups.getFirst().correlated());

        assertNull(groups.getFirst().rootCandidate());
    }

    private Failure failure(
            long incidentId,
            long deviceId,
            long seconds) {

        return new Failure(
                incidentId,
                deviceId,
                START.plusSeconds(seconds)
        );
    }

    private Connection connection(
            long source,
            long target) {

        return new Connection(source, target);
    }
}
