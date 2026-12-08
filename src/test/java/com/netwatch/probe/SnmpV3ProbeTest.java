
package com.netwatch.probe;

import com.netwatch.monitoring.enums.CheckStatus;
import com.netwatch.probe.model.ProbeResult;
import com.netwatch.probe.model.ProbeTarget;
import com.netwatch.probe.protocol.snmp.SnmpProbe;
import com.netwatch.probe.security.ProbeTargetPolicy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnmpV3ProbeTest {

    private ProbeTargetPolicy targetPolicy;
    private ProbeTarget target;

    @BeforeEach
    void setUp() {

        targetPolicy = mock(ProbeTargetPolicy.class);

        when(targetPolicy.isAllowed("127.0.0.1"))
                .thenReturn(true);

        target = new ProbeTarget(
                "127.0.0.1",
                161,
                null,
                1000
        );
    }

    @Test
    void shouldRejectMissingUsername() {

        SnmpProbe probe = new SnmpProbe(
                "",
                targetPolicy,
                "v3",
                "",
                "test-auth-password",
                "test-priv-password"
        );

        ProbeResult result = probe.execute(target);

        assertEquals(CheckStatus.UNKNOWN, result.status());

        assertEquals(
                "SNMPv3 username is not configured",
                result.errorMessage()
        );
    }

    @Test
    void shouldRejectShortAuthPassword() {

        SnmpProbe probe = new SnmpProbe(
                "",
                targetPolicy,
                "v3",
                "test-user",
                "short",
                "test-priv-password"
        );

        ProbeResult result = probe.execute(target);

        assertEquals(CheckStatus.UNKNOWN, result.status());

        assertEquals(
                "Invalid SNMPv3 credentials",
                result.errorMessage()
        );
    }

    @Test
    void shouldRejectShortPrivacyPassword() {

        SnmpProbe probe = new SnmpProbe(
                "",
                targetPolicy,
                "v3",
                "test-user",
                "test-auth-password",
                "short"
        );

        ProbeResult result = probe.execute(target);

        assertEquals(CheckStatus.UNKNOWN, result.status());

        assertEquals(
                "Invalid SNMPv3 credentials",
                result.errorMessage()
        );
    }

    @Test
    void shouldRejectForbiddenTarget() {

        when(targetPolicy.isAllowed("127.0.0.1"))
                .thenReturn(false);

        SnmpProbe probe = createValidProbe();

        ProbeResult result = probe.execute(target);

        assertEquals(CheckStatus.UNKNOWN, result.status());

        assertEquals(
                "Target is not allowed",
                result.errorMessage()
        );
    }

    @Test
    void shouldRejectInvalidPort() {

        SnmpProbe probe = createValidProbe();

        ProbeTarget invalidTarget = new ProbeTarget(
                "127.0.0.1",
                70000,
                null,
                1000
        );

        ProbeResult result = probe.execute(invalidTarget);

        assertEquals(CheckStatus.UNKNOWN, result.status());

        assertEquals(
                "Invalid SNMP port",
                result.errorMessage()
        );
    }

    @Test
    void shouldNotFallbackToCommunityAuthentication() {

        SnmpProbe probe = new SnmpProbe(
                "test-community",
                targetPolicy,
                "v3",
                "",
                "",
                ""
        );

        ProbeResult result = probe.execute(target);

        assertEquals(CheckStatus.UNKNOWN, result.status());

        assertEquals(
                "SNMPv3 username is not configured",
                result.errorMessage()
        );
    }

    private SnmpProbe createValidProbe() {

        return new SnmpProbe(
                "",
                targetPolicy,
                "v3",
                "test-user",
                "test-auth-password",
                "test-priv-password"
        );
    }
}
