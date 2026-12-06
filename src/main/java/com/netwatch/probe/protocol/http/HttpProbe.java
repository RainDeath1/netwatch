
package com.netwatch.probe.protocol.http;

import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.security.ProbeTargetPolicy;
import com.netwatch.probe.protocol.Probe;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Component
public class HttpProbe implements Probe {

    private final ProbeTargetPolicy targetPolicy;

    private final HttpClient client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .proxy(ProxySelector.of(null))
            .build();

    public HttpProbe(ProbeTargetPolicy targetPolicy) {
        this.targetPolicy = targetPolicy;
    }

    @Override
    public CheckType type() {
        return CheckType.HTTP;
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

        if (target.endpoint() == null
                || target.endpoint().isBlank()) {

            return ProbeResult.unknown(
                    "HTTP endpoint is required"
            );
        }

        URI uri;

        try {
            uri = URI.create(target.endpoint());

        } catch (IllegalArgumentException exception) {

            return ProbeResult.unknown(
                    "Invalid HTTP endpoint"
            );
        }

        String scheme = uri.getScheme();

        if (!"http".equalsIgnoreCase(scheme)
                && !"https".equalsIgnoreCase(scheme)) {

            return ProbeResult.unknown(
                    "Unsupported HTTP scheme"
            );
        }

        if (!target.host().equals(uri.getHost())
                || uri.getUserInfo() != null
                || uri.getFragment() != null) {

            return ProbeResult.unknown(
                    "Invalid endpoint host"
            );
        }

        int port = uri.getPort() == -1
                ? ("https".equalsIgnoreCase(scheme) ? 443 : 80)
                : uri.getPort();

        if (port < 1 || port > 65535
                || (target.port() != null
                && target.port() != port)) {

            return ProbeResult.unknown("Invalid HTTP port");
        }

        long startedAt = System.nanoTime();

        try {

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(uri)
                    .timeout(Duration.ofMillis(target.timeoutMs()))
                    .GET()
                    .build();

            HttpResponse<java.io.InputStream> response =
                    client.send(
                            request,
                            HttpResponse.BodyHandlers.ofInputStream()
                    );

            try (var body = response.body()) {

                long durationMs = TimeUnit.NANOSECONDS.toMillis(
                        System.nanoTime() - startedAt
                );

                int statusCode = response.statusCode();

                if (statusCode >= 200 && statusCode < 300) {
                    return ProbeResult.up(durationMs);
                }

                return ProbeResult.down(
                        "HTTP status: " + statusCode
                );
            }

        } catch (HttpTimeoutException exception) {

            return ProbeResult.down("HTTP request timed out");

        } catch (IOException exception) {

            return ProbeResult.down("HTTP connection failed");

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            return ProbeResult.unknown("HTTP check interrupted");

        } catch (IllegalArgumentException exception) {

            return ProbeResult.unknown("Invalid HTTP request");
        }
    }
}
