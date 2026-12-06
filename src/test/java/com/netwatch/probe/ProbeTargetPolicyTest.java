
package com.netwatch.probe;

import com.netwatch.probe.security.ProbeTargetPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProbeTargetPolicyTest {

    @Test
    void shouldAllowLocalhost() {

        ProbeTargetPolicy policy =
                new ProbeTargetPolicy("127.0.0.1/32");

        assertTrue(policy.isAllowed("127.0.0.1"));
        assertFalse(policy.isAllowed("127.0.0.2"));
    }

    @Test
    void shouldAllowConfiguredSubnet() {

        ProbeTargetPolicy policy =
                new ProbeTargetPolicy("192.168.56.0/24");

        assertTrue(policy.isAllowed("192.168.56.10"));
        assertTrue(policy.isAllowed("192.168.56.254"));
        assertFalse(policy.isAllowed("192.168.57.10"));
    }

    @Test
    void shouldSupportMultipleNetworks() {

        ProbeTargetPolicy policy =
                new ProbeTargetPolicy(
                        "127.0.0.1/32,192.168.56.0/24"
                );

        assertTrue(policy.isAllowed("127.0.0.1"));
        assertTrue(policy.isAllowed("192.168.56.20"));
        assertFalse(policy.isAllowed("8.8.8.8"));
    }

    @Test
    void shouldSupportSingleAddress() {

        ProbeTargetPolicy policy =
                new ProbeTargetPolicy("192.168.56.10");

        assertTrue(policy.isAllowed("192.168.56.10"));
        assertFalse(policy.isAllowed("192.168.56.11"));
    }

    @Test
    void shouldRejectInvalidAddresses() {

        ProbeTargetPolicy policy =
                new ProbeTargetPolicy("127.0.0.1/32");

        assertFalse(policy.isAllowed("localhost"));
        assertFalse(policy.isAllowed("127.0.0.999"));
        assertFalse(policy.isAllowed("127.1"));
        assertFalse(policy.isAllowed("127.000.0.1"));
        assertFalse(policy.isAllowed(null));
        assertFalse(policy.isAllowed(""));
    }

    @Test
    void shouldRejectInvalidConfiguration() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProbeTargetPolicy("invalid")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProbeTargetPolicy("192.168.56.0/33")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProbeTargetPolicy("0.0.0.0/0")
        );
    }
}
