
package com.netwatch.topology.engine;

import com.netwatch.topology.enums.LinkStatus;
import com.netwatch.topology.model.TopologyLink;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class LinkStatusEvaluatorTest {

    private final LinkStatusEvaluator evaluator =
            new LinkStatusEvaluator(300);

    private final Instant now =
            Instant.parse("2026-12-13T00:00:00Z");

    @Test
    void shouldReturnUpWhenBothInterfacesAreUp() {

        assertEquals(

                LinkStatus.UP,

                evaluate("UP", "UP", "UP", "UP")
        );
    }

    @Test
    void shouldReturnDownWhenSourceInterfaceIsDown() {

        assertEquals(

                LinkStatus.DOWN,

                evaluate("UP", "DOWN", "UP", "UP")
        );
    }

    @Test
    void shouldReturnDownWhenTargetInterfaceIsDown() {

        assertEquals(

                LinkStatus.DOWN,

                evaluate("UP", "UP", "UP", "DOWN")
        );
    }

    @Test
    void shouldReturnDisabledForAdministrativeShutdown() {

        assertEquals(

                LinkStatus.DISABLED,

                evaluate("UP", "UP", "DOWN", "DOWN")
        );
    }

    @Test
    void shouldReturnDisabledWhenDeviceIsDisabled() {

        TopologyLink link = createLink(

                "UP", "UP",

                "UP", "UP",

                now, now,

                false, true
        );

        assertEquals(

                LinkStatus.DISABLED,

                evaluator.evaluate(link, now)
        );
    }

    @Test
    void shouldReturnUnknownForStaleInterfaceData() {

        TopologyLink link = createLink(

                "UP", "UP",

                "UP", "UP",

                now.minusSeconds(301), now,

                true, true
        );

        assertEquals(

                LinkStatus.UNKNOWN,

                evaluator.evaluate(link, now)
        );
    }

    @Test
    void shouldReturnUnknownWithoutPollingTimestamp() {

        TopologyLink link = createLink(

                "UP", "UP",

                null, null,

                now, null,

                true, true
        );

        assertEquals(

                LinkStatus.UNKNOWN,

                evaluator.evaluate(link, now)
        );
    }

    @Test
    void shouldPreferConfirmedDownOverUnknown() {

        TopologyLink link = createLink(

                "UP", "DOWN",

                "UP", "UP",

                now, now.minusSeconds(301),

                true, true
        );

        assertEquals(

                LinkStatus.DOWN,

                evaluator.evaluate(link, now)
        );
    }

    @Test
    void shouldReturnUnknownForTestingAndDormant() {

        assertEquals(

                LinkStatus.UNKNOWN,

                evaluate("TESTING", "TESTING", "UP", "UP")
        );

        assertEquals(

                LinkStatus.UNKNOWN,

                evaluate("UP", "DORMANT", "UP", "UP")
        );
    }

    @Test
    void shouldHandleLowerLayerDownAndNotPresent() {

        assertEquals(

                LinkStatus.DOWN,

                evaluate("UP", "LOWER_LAYER_DOWN", "UP", "UP")
        );

        assertEquals(

                LinkStatus.DOWN,

                evaluate("UP", "NOT_PRESENT", "UP", "UP")
        );
    }

    @Test
    void shouldAcceptDataAtMaximumAgeBoundary() {

        TopologyLink link = createLink(

                "UP", "UP",

                "UP", "UP",

                now.minusSeconds(300),

                now.minusSeconds(300),

                true, true
        );

        assertEquals(

                LinkStatus.UP,

                evaluator.evaluate(link, now)
        );
    }

    @Test
    void shouldRejectFuturePollingTimestamp() {

        TopologyLink link = createLink(

                "UP", "UP",

                "UP", "UP",

                now.plusSeconds(60), now,

                true, true
        );

        assertEquals(

                LinkStatus.UNKNOWN,

                evaluator.evaluate(link, now)
        );
    }

    private LinkStatus evaluate(
            String sourceAdmin,
            String sourceOper,
            String targetAdmin,
            String targetOper) {

        TopologyLink link = createLink(

                sourceAdmin,
                sourceOper,

                targetAdmin,
                targetOper,

                now,
                now,

                true,
                true
        );

        return evaluator.evaluate(link, now);
    }

    private TopologyLink createLink(
            String sourceAdmin,
            String sourceOper,
            String targetAdmin,
            String targetOper,
            Instant sourcePolledAt,
            Instant targetPolledAt,
            boolean sourceEnabled,
            boolean targetEnabled) {

        return new TopologyLink(

                1L,

                "Laboratory Uplink",

                "FIBER",

                1L,
                2L,

                10L,
                20L,

                "ge-0/0/0",
                "Gi1/0/1",

                sourceAdmin,
                sourceOper,

                targetAdmin,
                targetOper,

                sourcePolledAt,
                targetPolledAt,

                now.minusSeconds(3600),

                sourceEnabled,
                targetEnabled,

                LinkStatus.UNKNOWN
        );
    }
}
