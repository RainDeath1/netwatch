
package com.netwatch.probe;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.protocol.icmp.IcmpProbe;
import com.netwatch.probe.security.ProbeTargetPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IcmpProbeTest {

    private final IcmpProbe probe =
            new IcmpProbe(
                    new ProbeTargetPolicy("127.0.0.1/32")
            );

    @Test
    void shouldReturnIcmpType() {

        assertEquals(
                CheckType.ICMP,
                probe.type()
        );
    }

    @Test
    void shouldPingLocalhost() {

        ProbeTarget target = new ProbeTarget(
                "127.0.0.1",
                null,
                null,
                3000
        );

        ProbeResult result = probe.execute(target);

        assertEquals(
                CheckStatus.UP,
                result.status(),
                result.errorMessage()
        );

        assertNotNull(result.durationMs());
        assertNull(result.errorMessage());

        System.out.println(
                "ICMP result: " + result
        );
    }

    @Test
    void shouldRejectUnauthorizedTarget() {

        ProbeTarget target = new ProbeTarget(
                "192.168.56.10",
                null,
                null,
                3000
        );

        ProbeResult result = probe.execute(target);

        assertEquals(
                CheckStatus.UNKNOWN,
                result.status()
        );

        assertEquals(
                "Target is not allowed",
                result.errorMessage()
        );
    }

    @Test
    void shouldRejectInvalidTimeout() {

        ProbeTarget target = new ProbeTarget(
                "127.0.0.1",
                null,
                null,
                0
        );

        ProbeResult result = probe.execute(target);

        assertEquals(
                CheckStatus.UNKNOWN,
                result.status()
        );
    }
}
