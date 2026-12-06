
package com.netwatch.probe;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.monitoring.enums.CheckType;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.protocol.http.HttpProbe;
import com.netwatch.probe.security.ProbeTargetPolicy;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.*;

class HttpProbeTest {

    private static final HttpProbe probe =
            new HttpProbe(
                    new ProbeTargetPolicy("127.0.0.1/32")
            );
    private HttpServer server;
    private int port;

    @BeforeEach
    void setUp() throws Exception {

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        server.createContext("/health", exchange -> {

            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });

        server.createContext("/error", exchange -> {

            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });

        server.createContext("/redirect", exchange -> {

            exchange.getResponseHeaders()
                    .add("Location", "/health");

            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });

        server.start();

        port = server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {

        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void shouldReturnHttpType() {

        assertEquals(CheckType.HTTP, probe.type());
    }

    @Test
    void shouldReturnUpForSuccessfulResponse() {

        ProbeResult result = execute("/health");

        assertEquals(CheckStatus.UP, result.status());
        assertNotNull(result.durationMs());
    }

    @Test
    void shouldReturnDownForServiceUnavailable() {

        ProbeResult result = execute("/error");

        assertEquals(CheckStatus.DOWN, result.status());

        assertEquals(
                "HTTP status: 503",
                result.errorMessage()
        );
    }

    @Test
    void shouldNotFollowRedirects() {

        ProbeResult result = execute("/redirect");

        assertEquals(CheckStatus.DOWN, result.status());

        assertEquals(
                "HTTP status: 302",
                result.errorMessage()
        );
    }

    @Test
    void shouldRejectDifferentEndpointHost() {

        ProbeResult result = probe.execute(
                new ProbeTarget(
                        "127.0.0.1",
                        80,
                        "http://192.168.56.10/",
                        3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }

    @Test
    void shouldRejectMissingEndpoint() {

        ProbeResult result = probe.execute(
                new ProbeTarget(
                        "127.0.0.1",
                        80,
                        null,
                        3000
                )
        );

        assertEquals(CheckStatus.UNKNOWN, result.status());
    }

    private ProbeResult execute(String path) {

        return probe.execute(
                new ProbeTarget(
                        "127.0.0.1",
                        port,
                        "http://127.0.0.1:" + port + path,
                        3000
                )
        );
    }
}
