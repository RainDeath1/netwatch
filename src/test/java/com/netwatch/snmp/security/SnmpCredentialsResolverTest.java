
package com.netwatch.snmp.security;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpCredentials;
import com.netwatch.snmp.model.SnmpProfile;
import com.netwatch.snmp.security.SnmpCredentialsResolver;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class SnmpCredentialsResolverTest {

    private MockEnvironment environment;
    private SnmpCredentialsResolver resolver;

    @BeforeEach
    void setUp() {

        environment = new MockEnvironment();

        resolver = new SnmpCredentialsResolver(
                environment
        );
    }

    @Test
    void shouldResolveV2cCredentials() {

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_CISCO_COMMUNITY",
                "test-community"
        );

        SnmpCredentials credentials = resolver.resolve(
                profile(SnmpVersion.V2C, "CISCO", true)
        ).orElseThrow();

        assertEquals(
                SnmpVersion.V2C,
                credentials.version()
        );

        assertEquals(
                "test-community",
                credentials.community()
        );

        assertNull(credentials.authPassword());
    }

    @Test
    void shouldResolveV3Credentials() {

        configureV3();

        SnmpCredentials credentials = resolver.resolve(
                profile(SnmpVersion.V3, "LINUX", true)
        ).orElseThrow();

        assertEquals(
                SnmpVersion.V3,
                credentials.version()
        );

        assertEquals(
                "test-user",
                credentials.username()
        );

        assertEquals(
                "test-auth-password",
                credentials.authPassword()
        );

        assertEquals(
                "test-priv-password",
                credentials.privPassword()
        );

        assertNull(credentials.community());
    }

    @Test
    void shouldRejectMissingCommunity() {

        assertTrue(
                resolver.resolve(
                        profile(
                                SnmpVersion.V2C,
                                "CISCO",
                                true
                        )
                ).isEmpty()
        );
    }

    @Test
    void shouldRejectMissingUsername() {

        configureV3();

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_USERNAME",
                ""
        );

        assertTrue(
                resolver.resolve(
                        profile(SnmpVersion.V3, "LINUX", true)
                ).isEmpty()
        );
    }

    @Test
    void shouldRejectShortAuthPassword() {

        configureV3();

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_AUTH_PASSWORD",
                "short"
        );

        assertTrue(
                resolver.resolve(
                        profile(SnmpVersion.V3, "LINUX", true)
                ).isEmpty()
        );
    }

    @Test
    void shouldRejectShortPrivacyPassword() {

        configureV3();

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_PRIV_PASSWORD",
                "short"
        );

        assertTrue(
                resolver.resolve(
                        profile(SnmpVersion.V3, "LINUX", true)
                ).isEmpty()
        );
    }

    @Test
    void shouldRejectDisabledProfile() {

        configureV3();

        assertTrue(
                resolver.resolve(
                        profile(SnmpVersion.V3, "LINUX", false)
                ).isEmpty()
        );
    }

    @Test
    void shouldRejectInvalidCredentialKey() {

        assertTrue(
                resolver.resolve(
                        profile(
                                SnmpVersion.V3,
                                "invalid key",
                                true
                        )
                ).isEmpty()
        );
    }

    @Test
    void shouldHideCredentialsInToString() {

        configureV3();

        SnmpCredentials credentials = resolver.resolve(
                profile(SnmpVersion.V3, "LINUX", true)
        ).orElseThrow();

        String text = credentials.toString();

        assertFalse(text.contains("test-auth-password"));
        assertFalse(text.contains("test-priv-password"));
        assertFalse(text.contains("test-user"));

        assertTrue(text.contains("REDACTED"));
    }

    private void configureV3() {

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_USERNAME",
                "test-user"
        );

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_AUTH_PASSWORD",
                "test-auth-password"
        );

        environment.setProperty(
                "NETWATCH_SNMP_PROFILE_LINUX_PRIV_PASSWORD",
                "test-priv-password"
        );
    }

    private SnmpProfile profile(
            SnmpVersion version,
            String key,
            boolean enabled) {

        return new SnmpProfile(
                1L,
                7L,
                version,
                key,
                enabled,
                Instant.EPOCH,
                Instant.EPOCH
        );
    }
}
