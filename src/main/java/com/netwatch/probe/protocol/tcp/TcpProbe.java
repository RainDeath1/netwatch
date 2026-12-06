
package com.netwatch.probe.protocol.tcp;

import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;
import com.netwatch.probe.protocol.Probe;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.*;
import java.util.concurrent.TimeUnit;

@Component
public class TcpProbe implements Probe {

    private final ProbeTargetPolicy targetPolicy;

    public TcpProbe(ProbeTargetPolicy targetPolicy) {
        this.targetPolicy = targetPolicy;
    }

    @Override
    public CheckType type() {
        return CheckType.TCP;
    }

    @Override
    public ProbeResult execute(ProbeTarget target) {

        if (!targetPolicy.isAllowed(target.host())) {
            return ProbeResult.unknown("Target is not allowed");
        }

        if (target.port() == null
                || target.port() < 1
                || target.port() > 65535) {

            return ProbeResult.unknown("Invalid TCP port");
        }

        if (target.timeoutMs() < 100
                || target.timeoutMs() > 60000) {

            return ProbeResult.unknown("Invalid timeout");
        }

        long startedAt = System.nanoTime();

        try (Socket socket = new Socket(Proxy.NO_PROXY)) {

            socket.connect(
                    new InetSocketAddress(
                            target.host(),
                            target.port()
                    ),
                    target.timeoutMs()
            );

            long durationMs = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedAt
            );

            return ProbeResult.up(durationMs);

        } catch (SocketTimeoutException exception) {

            return ProbeResult.down("TCP connection timed out");

        } catch (ConnectException exception) {

            return ProbeResult.down("TCP connection refused");

        } catch (NoRouteToHostException exception) {

            return ProbeResult.down("No route to host");

        } catch (IOException exception) {

            return ProbeResult.unknown("TCP check execution failed");
        }
    }
}
