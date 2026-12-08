
package com.netwatch.snmp.security;

import com.netwatch.snmp.enums.SnmpVersion;
import com.netwatch.snmp.model.SnmpCredentials;
import com.netwatch.snmp.model.SnmpProfile;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class SnmpCredentialsResolver {

    private final Environment environment;

    public SnmpCredentialsResolver(
            Environment environment) {

        this.environment = environment;
    }

    public Optional<SnmpCredentials> resolve(
            SnmpProfile profile) {

        if (profile == null || !profile.enabled()) {

            return Optional.empty();
        }

        String key = profile.credentialKey();

        if (key == null
                || !key.matches("^[A-Z][A-Z0-9_]{0,47}$")
                || profile.version() == null) {

            return Optional.empty();
        }

        String prefix =
                "NETWATCH_SNMP_PROFILE_" + key + "_";

        return switch (profile.version()) {

            case V2C -> resolveV2c(prefix);

            case V3 -> resolveV3(prefix);
        };
    }

    private Optional<SnmpCredentials> resolveV2c(
            String prefix) {

        String community = environment.getProperty(
                prefix + "COMMUNITY"
        );

        if (isMissing(community)) {

            return Optional.empty();
        }

        return Optional.of(
                new SnmpCredentials(
                        SnmpVersion.V2C,
                        community,
                        null,
                        null,
                        null
                )
        );
    }

    private Optional<SnmpCredentials> resolveV3(
            String prefix) {

        String username = environment.getProperty(
                prefix + "USERNAME"
        );

        String authPassword = environment.getProperty(
                prefix + "AUTH_PASSWORD"
        );

        String privPassword = environment.getProperty(
                prefix + "PRIV_PASSWORD"
        );

        if (isMissing(username)
                || isMissing(authPassword)
                || isMissing(privPassword)
                || authPassword.length() < 8
                || privPassword.length() < 8) {

            return Optional.empty();
        }

        return Optional.of(
                new SnmpCredentials(
                        SnmpVersion.V3,
                        null,
                        username,
                        authPassword,
                        privPassword
                )
        );
    }

    private boolean isMissing(String value) {

        return value == null || value.isBlank();
    }
}
