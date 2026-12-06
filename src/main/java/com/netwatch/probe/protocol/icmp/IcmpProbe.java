
package com.netwatch.probe.protocol.icmp;

import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;
import com.netwatch.probe.protocol.Probe;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Component
public class IcmpProbe implements Probe {

    private final ProbeTargetPolicy targetPolicy;

    private static final Pattern WINDOWS_REPLY =
            Pattern.compile("(?i)\\bTTL\\s*=\\s*\\d+");

    public IcmpProbe(ProbeTargetPolicy targetPolicy) {
        this.targetPolicy = targetPolicy;
    }

    @Override
    public CheckType type() {
        return CheckType.ICMP;
    }

    @Override
    public ProbeResult execute(ProbeTarget target) {

        if (!targetPolicy.isAllowed(target.host())) {
            return ProbeResult.unknown("Target is not allowed");
        }

        if (target.timeoutMs() < 100
                || target.timeoutMs() > 60000) {

            return ProbeResult.unknown("Invalid timeout");
        }

        String os = System.getProperty("os.name")
                .toLowerCase(Locale.ROOT);

        boolean windows = os.startsWith("windows");

        List<String> command;

        if (windows) {

            command = List.of(
                    "ping.exe",
                    "-4",
                    "-n", "1",
                    "-w", String.valueOf(target.timeoutMs()),
                    target.host()
            );

        } else if (os.contains("linux")) {

            command = List.of(
                    "ping",
                    "-4",
                    "-n",
                    "-c", "1",
                    "-W",
                    String.valueOf(target.timeoutMs() / 1000.0),
                    target.host()
            );

        } else {

            return ProbeResult.unknown(
                    "Unsupported operating system"
            );
        }

        Process process = null;

        long startedAt = System.nanoTime();

        try {

            process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();

            boolean finished = process.waitFor(
                    target.timeoutMs() + 1000L,
                    TimeUnit.MILLISECONDS
            );

            if (!finished) {

                process.destroyForcibly();

                return ProbeResult.unknown(
                        "Ping process exceeded execution timeout"
                );
            }

            String output = new String(
                    process.getInputStream().readAllBytes(),
                    StandardCharsets.ISO_8859_1
            );

            long durationMs = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedAt
            );

            if (windows) {

                if (WINDOWS_REPLY.matcher(output).find()) {
                    return ProbeResult.up(durationMs);
                }

                return ProbeResult.down(
                        "ICMP Echo Reply not received"
                );
            }

            if (process.exitValue() == 0) {
                return ProbeResult.up(durationMs);
            }

            if (process.exitValue() == 1) {
                return ProbeResult.down(
                        "ICMP Echo Reply not received"
                );
            }

            return ProbeResult.unknown("Ping execution failed");

        } catch (IOException exception) {

            return ProbeResult.unknown(
                    "Unable to start or read ping process"
            );

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            return ProbeResult.unknown(
                    "ICMP check interrupted"
            );

        } finally {

            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}
