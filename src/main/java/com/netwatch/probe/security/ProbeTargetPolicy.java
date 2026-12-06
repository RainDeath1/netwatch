
package com.netwatch.probe.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class ProbeTargetPolicy {

    private final List<Network> allowedNetworks;

    public ProbeTargetPolicy(
            @Value("${netwatch.probe.allowed-hosts:127.0.0.1/32}")
            String configuredHosts) {

        allowedNetworks = Arrays.stream(
                        configuredHosts.split(",", -1)
                )
                .map(String::strip)
                .map(ProbeTargetPolicy::parseNetwork)
                .toList();
    }

    public boolean isAllowed(String host) {

        try {

            long address = parseIpv4(host);

            return allowedNetworks.stream()
                    .anyMatch(network ->
                            (address & network.mask())
                                    == network.address()
                    );

        } catch (IllegalArgumentException exception) {

            return false;
        }
    }

    private static Network parseNetwork(String value) {

        String[] parts = value.split("/", -1);

        if (parts.length > 2) {
            throw new IllegalArgumentException(
                    "Invalid network: " + value
            );
        }

        long address = parseIpv4(parts[0]);

        int prefix = parts.length == 2
                ? Integer.parseInt(parts[1])
                : 32;

        if (prefix < 1 || prefix > 32) {

            throw new IllegalArgumentException(
                    "Invalid network prefix: " + value
            );
        }

        long mask = (0xFFFFFFFFL << (32 - prefix))
                & 0xFFFFFFFFL;

        return new Network(
                address & mask,
                mask
        );
    }

    private static long parseIpv4(String host) {

        if (host == null) {
            throw new IllegalArgumentException(
                    "Host is required"
            );
        }

        String[] parts = host.split("\\.", -1);

        if (parts.length != 4) {

            throw new IllegalArgumentException(
                    "Invalid IPv4 address"
            );
        }

        long address = 0;

        for (String part : parts) {

            if (!part.matches("0|[1-9][0-9]{0,2}")) {

                throw new IllegalArgumentException(
                        "Invalid IPv4 address"
                );
            }

            int octet = Integer.parseInt(part);

            if (octet > 255) {

                throw new IllegalArgumentException(
                        "Invalid IPv4 octet"
                );
            }

            address = (address << 8) | octet;
        }

        return address;
    }

    private record Network(
            long address,
            long mask
    ) {
    }
}
