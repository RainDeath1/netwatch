
package com.netwatch.probe;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.protocol.tcp.TcpProbe;
import com.netwatch.probe.security.ProbeTargetPolicy;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.*;

class TcpProbeTest {

    private final TcpProbe probe =
            new TcpProbe(
                    new ProbeTargetPolicy("127.0.0.1/32")
            );

    @Test
    void shouldReturnTcpType() {

        assertEquals(CheckType.TCP, probe.type());
    }

    @Test
    void shouldConnectToOpenPort() throws Exception {

        try (ServerSocket server = new ServerSocket()) {

            server.bind(
                    new InetSocketAddress("127.0.0.1", 0)
            );

            ProbeTarget target = new ProbeTarget(
                    "127.0.0.1",
                    server.getLocalPort(),
                    null,
                    3000
            );

            ProbeResult result = probe.execute(target);

            assertEquals(CheckStatus.UP, result.status());
            assertNotNull(result.durationMs());
            assertNull(result.errorMessage());
        }
    }

    @Test
    void shouldRejectMissingPort() {

        ProbeResult result = probe.execute(
                new ProbeTarget(
                        "127.0.0.1", null, null, 3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }

    @Test
    void shouldRejectUnauthorizedTarget() {

        ProbeResult result = probe.execute(
                new ProbeTarget(
                        "192.168.56.10", 22, null, 3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }

    @Test
    void shouldRejectInvalidTimeout() {

        ProbeResult result = probe.execute(
                new ProbeTarget(
                        "127.0.0.1", 22, null, 0
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }
}
